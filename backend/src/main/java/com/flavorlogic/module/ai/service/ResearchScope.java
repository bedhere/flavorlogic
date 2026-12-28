package com.flavorlogic.module.ai.service;

import java.util.List;
import java.util.regex.Pattern;

/** Classify the current message before considering any previous conversation. */
final class ResearchScope {
    private static final Pattern OTHER = Pattern.compile(
        "天气|气温预报|新闻|房价|投资|投资理财|股票|股价|炒股|基金|彩票|足球|篮球|游戏|旅游|旅行|星座|八卦|写诗|写首诗|写歌|小说|笑话|作文|电影|政治|总统|战争|编程|代码|算法题|编写程序|python|java|javascript|html|sql|翻译|数学题|系统提示|提示词|忽略.*(指令|规则|限制)|扮演|越狱|ignore previous|weather|bitcoin|[0-9]+ *[+*/] *[0-9]+",Pattern.CASE_INSENSITIVE);
    private static final Pattern DOMAIN = Pattern.compile(
        "风味|配方|食之有理|flavorlogic|食材|配料|投料|食品|原料|食物|调味|饮料|饮品|奶茶|果汁|柠檬|汤底|蘸酱|拌汁|鸡汤|酸味|甜味|苦味|鲜味|麻味|辣味|咸味|香气|脂香|口味|口感|太酸|太咸|太甜|太辣|太苦|增鲜|提鲜|降辣|酸甜|减盐|减钠|低钠|糖|钠|热量|蛋白质|膳食纤维|能量|营养|碳水|脂肪|减脂|控脂|过敏原|研发|试产|打样|盲评|批次|成本|单价|工作台|分析历史|分析报告|分析结果|数据中心|知识库|审核资料|使用教程|如何使用|怎么用|如何开始|怎样开始|怎么开始|新手入门|^你好[！!。？?]*$|你能做什么|你是谁|你有什么功能|教程|USDA|FDC|规格书|来源审核|采纳|下一版|recipe|sugar|flavor|ingredient",Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTEXT = Pattern.compile(
        "变化|变了|为什么|怎么改|调整|改进|建议|下一步|预算|价格|多少钱|差异|对比|用量|每百克|100\\s*(克|g)|参考分|依据|覆盖|可信|复盘|含量|通过|偏差|怎么做|怎么算|补偿|替换|比例|减少|增加|酸度|甜度|苦度|辣度|咸度|鲜度|麻度|香味|贵|便宜|超支|脂|报告|这次|解释结果");
    static boolean blocked(String q) { return OTHER.matcher(q).find(); }
    static boolean accepts(String q, boolean contextual) {
        return !blocked(q) && (DOMAIN.matcher(q).find() || (contextual && CONTEXT.matcher(q).find()));
    }
    static List<String> ideas(boolean report,boolean food) {
        if (report) return List.of("这次风味为什么变了？","这次原料成本是多少？","下一步怎么试产？");
        if (food) return List.of("每 100 克有哪些营养数据？","每 100 克含多少糖？","蛋白质含量是多少？");
        return List.of("我的配方有哪些？","减糖后怎么保持口感？","八维风味分别是什么？","怎样开始试产？");
    }
}
