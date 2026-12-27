package com.flavorlogic.module.knowledge.service.impl;

import com.flavorlogic.module.knowledge.dao.CrawlJobDao;
import com.flavorlogic.module.knowledge.dao.SourceSiteDao;
import com.flavorlogic.module.knowledge.dao.impl.CrawlJobDaoImpl;
import com.flavorlogic.module.knowledge.dao.impl.SourceSiteDaoImpl;
import com.flavorlogic.module.knowledge.model.CrawlJob;
import com.flavorlogic.module.knowledge.model.SourceDocument;
import com.flavorlogic.module.knowledge.model.SourceSite;
import com.flavorlogic.common.service.BaseService;
import com.flavorlogic.module.knowledge.service.CrawlJobService;
import com.flavorlogic.common.persistence.JdbcHelper;
import com.flavorlogic.module.reference.UsdaImporter;
import com.flavorlogic.module.knowledge.dao.impl.SourceDocumentDaoImpl;
import com.flavorlogic.common.util.BizException;
import com.flavorlogic.common.util.DateTimeUtil;
import com.flavorlogic.common.util.PublicDocumentFetcher;
import com.flavorlogic.common.util.PublicUrlGuard;
import com.flavorlogic.common.util.RobotsPolicy;
import com.flavorlogic.common.util.TextUtil;
import com.flavorlogic.common.util.ValidationUtil;

import java.io.IOException;
import java.util.List;

/**
 * 受控资料采集任务：每次只获取一个白名单 URL，不递归跟踪链接，不自动调度。
 */
public class CrawlJobServiceImpl extends BaseService implements CrawlJobService {

    private final CrawlJobDao jobDao = new CrawlJobDaoImpl();
    private final SourceSiteDao siteDao = new SourceSiteDaoImpl();

    @Override
    public List<CrawlJob> list(Long siteId, String status) {
        return read(conn -> jobDao.list(conn, siteId, TextUtil.isBlank(status) ? null : status.trim()));
    }

    @Override
    public CrawlJob detail(Long id) {
        if (id == null) {
            throw BizException.badRequest("缺少采集任务编号");
        }
        return read(conn -> {
            CrawlJob job = jobDao.findById(conn, id);
            if (job == null) {
                throw BizException.notFound("采集任务不存在");
            }
            return job;
        });
    }

    @Override
    public CrawlJob create(Long operatorId, Long siteId, String seedUrl) {
        if (operatorId == null || siteId == null) {
            throw BizException.badRequest("缺少操作人或来源站点编号");
        }
        return write(conn -> {
            SourceSite site = siteDao.findById(conn, siteId);
            if (site == null) {
                throw BizException.notFound("来源站点不存在");
            }
            ensureRunnable(site);
            String target = TextUtil.isBlank(seedUrl) ? site.getBaseUrl()
                    : ValidationUtil.optionalUrl(seedUrl, "采集地址");
            try {
                if (!RobotsPolicy.sameHost(site.getBaseUrl(), target)) {
                    throw BizException.badRequest("采集地址必须属于来源站点根域名");
                }
            } catch (IOException e) {
                throw BizException.badRequest(e.getMessage());
            }
            if (target.length()>500 || !target.startsWith("https://") || target.matches("(?i).*[?&](api[_-]?key|token|password|secret)=.*")) {
                throw BizException.badRequest("请提供不含密钥、最多 500 字符的公开 HTTPS 地址");
            }
            if (UsdaImporter.ORIGIN.equals(site.getBaseUrl())) UsdaImporter.validate(target);
            CrawlJob job = new CrawlJob();
            job.setSiteId(siteId);
            job.setSeedUrl(target);
            job.setCreatedBy(operatorId);
            job.setId(jobDao.insert(conn, job));
            return jobDao.findById(conn, job.getId());
        });
    }

    @Override
    public CrawlJob run(Long operatorId, Long id) {
        if (operatorId == null || id == null) {
            throw BizException.badRequest("缺少操作人或采集任务编号");
        }
        if (!"true".equalsIgnoreCase(System.getenv("FLAVORLOGIC_CRAWL_ENABLED"))) {
            throw BizException.forbidden("自动采集默认关闭；需由部署环境显式启用 FLAVORLOGIC_CRAWL_ENABLED=true");
        }
        CrawlJob job = detail(id);
        if (!CrawlJob.PENDING.equals(job.getStatus())) {
            throw BizException.conflict("只有 PENDING 状态的任务可以执行");
        }
        SourceSite site = write(conn -> {
            JdbcHelper.queryOne(conn,"SELECT id FROM source_site WHERE id=? FOR UPDATE",r->r.getLong(1),job.getSiteId());
            SourceSite current = siteDao.findById(conn, job.getSiteId());
            if (current == null) throw BizException.notFound("来源站点不存在");
            ensureRunnable(current);
            JdbcHelper.update(conn,"UPDATE crawl_job SET status='FAILED',finished_at=NOW(),error_message='任务超时中断' "
                    +"WHERE site_id=? AND status='RUNNING' AND started_at<NOW()-INTERVAL 15 MINUTE",job.getSiteId());
            if (JdbcHelper.queryLong(conn,"SELECT COUNT(*) FROM crawl_job WHERE site_id=? AND "
                    +"(status='RUNNING' OR TIMESTAMPDIFF(MICROSECOND,started_at,NOW(3))<?)",
                    job.getSiteId(),(current.getRequestIntervalMs()+1000L)*1000)>0) {
                throw BizException.conflict("该来源正在采集或未达到请求间隔，请稍后执行这条待处理任务");
            }
            if (jobDao.markRunning(conn, id, DateTimeUtil.now()) != 1) {
                throw BizException.conflict("采集任务状态已改变，请刷新后重试");
            }
            return current;
        });

        try {
            PublicUrlGuard.requirePublicHttpUrl(job.getSeedUrl());
            if (!TextUtil.isBlank(site.getRobotsUrl())) {
                PublicUrlGuard.requirePublicHttpUrl(site.getRobotsUrl());
            }
            RobotsPolicy.ensureAllowed(site, job.getSeedUrl());
            SourceDocument document;
            if (UsdaImporter.ORIGIN.equals(site.getBaseUrl())) {
                document = UsdaImporter.fetch(job.getSeedUrl());
            } else {
                PublicDocumentFetcher.FetchedDocument fetched = PublicDocumentFetcher.fetch(job.getSeedUrl());
                document = new SourceDocument();
                document.setUrl(job.getSeedUrl());
                document.setTitle(TextUtil.truncate(fetched.getTitle(),300));
                document.setSummary(TextUtil.truncate(fetched.getSummary(),1000));
                document.setContentText(fetched.getContent());
            }
            document.setSiteId(site.getId());
            document.setCrawlJobId(id);
            document.setSourceType(site.getSourceType());
            document.setLicenseType(site.getLicenseType());
            document.setEvidenceLevel("UNVERIFIED");
            document.setFetchedAt(DateTimeUtil.now());
            document.setContentText(ValidationUtil.requireText(document.getContentText(),"采集正文",200000));
            document.setTitle(ValidationUtil.requireText(document.getTitle(),"来源标题",300));
            document.setReviewStatus(SourceDocument.REVIEW_PENDING);
            document.setContentHash(TextUtil.sha256Hex(document.getTitle()+"\n"+document.getContentText()));
            writeVoid(conn -> {
                SourceDocumentDaoImpl docs = new SourceDocumentDaoImpl();
                SourceDocument existing = docs.findByUrl(conn,document.getUrl());
                if (existing==null) existing=docs.findByHash(conn,document.getContentHash());
                if (existing!=null) throw BizException.conflict("资料已存在，文档 #"+existing.getId()+"，无需重复采集");
                docs.insert(conn,document);
                jobDao.finish(conn,id,CrawlJob.COMPLETED,DateTimeUtil.now(),1,1,0,null);
            });
        } catch (Exception e) {
            String message = (e instanceof BizException || e instanceof IOException) ? TextUtil.truncate(e.getMessage(), 500) : "采集内容无法解析，请核对来源格式";
            finish(id, CrawlJob.FAILED, 1, 0, 1, TextUtil.defaultIfBlank(message, "采集失败"));
        }
        return detail(id);
    }

    private void finish(Long id, String status, int fetched, int success, int failed, String message) {
        write(conn -> jobDao.finish(conn, id, status, DateTimeUtil.now(), fetched, success, failed, message));
    }

    private void ensureRunnable(SourceSite site) {
        if (!Integer.valueOf(1).equals(site.getStatus())) {
            throw BizException.conflict("来源站点已停用");
        }
        if (!Integer.valueOf(1).equals(site.getCrawlAllowed())) {
            throw BizException.forbidden("来源站点尚未通过自动获取许可审核");
        }
    }
}
