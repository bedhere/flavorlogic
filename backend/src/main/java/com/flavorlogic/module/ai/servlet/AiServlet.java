package com.flavorlogic.module.ai.servlet;

import com.flavorlogic.common.servlet.BaseServlet;
import com.flavorlogic.common.util.BizException;
import com.flavorlogic.module.ai.model.ResearchQuestion;
import com.flavorlogic.module.ai.service.ResearchAssistant;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

@WebServlet({"/api/ai/*","/api/admin/ai/*"})
public final class AiServlet extends BaseServlet {
    private final ResearchAssistant service=new ResearchAssistant();

    @Override protected void doGet(HttpServletRequest req,HttpServletResponse res) {
        handle(req,res,()->{
            if (!"/status".equals(req.getPathInfo())) throw BizException.notFound("接口不存在");
            return service.status(requireUser(req).isAdmin());
        });
    }

    @Override protected void doPost(HttpServletRequest req,HttpServletResponse res) {
        handle(req,res,()->{
            boolean extract="/api/admin/ai".equals(req.getServletPath()) && "/extract".equals(req.getPathInfo());
            if (!extract && !"/ask".equals(req.getPathInfo())) throw BizException.notFound("接口不存在");
            long uid=extract ? requireAdmin(req).getId() : requireUserId(req);
            return service.respond(uid,readBody(req,ResearchQuestion.class),extract);
        });
    }
}
