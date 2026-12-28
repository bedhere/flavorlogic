package com.flavorlogic.module.recipe.servlet;

import com.flavorlogic.common.servlet.BaseServlet;
import com.flavorlogic.common.service.Services;
import com.flavorlogic.common.util.BizException;
import com.flavorlogic.common.util.OperationLog;
import com.flavorlogic.module.recipe.model.Recipe;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.*;

@WebServlet("/api/admin/recipes/*")
public final class AdminRecipeServlet extends BaseServlet {
    private Long recipeId(HttpServletRequest req) {
        if (req.getPathInfo()==null || !req.getPathInfo().matches("/[0-9]+") || pathId(req)==null)
            throw BizException.badRequest("配方编号无效");
        return pathId(req);
    }

    @Override
    protected void doGet(HttpServletRequest req,HttpServletResponse res) {
        handle(req,res,()->{
            requireAdmin(req);
            if (pathSegment(req,0)==null)
                return Services.recipe().adminPage(param(req,"keyword",""),intParam(req,"page",1));
            Long id = recipeId(req);
            return Services.recipe().detail(Services.recipe().ownerOf(id),id);
        });
    }

    @Override
    protected void doPost(HttpServletRequest req,HttpServletResponse res) {
        handle(req,res,()->{
            Long operator = requireAdmin(req).getId();
            Recipe recipe = readBody(req,Recipe.class);
            if (recipe.getId()!=null || pathSegment(req,0)!=null) throw BizException.badRequest("新建时请勿指定配方编号");
            Recipe saved = Services.recipe().create(operator,recipe);
            OperationLog.record(req,"新建配方","配方#"+saved.getId(),"成功");
            return saved;
        });
    }

    @Override
    protected void doPut(HttpServletRequest req,HttpServletResponse res) {
        handle(req,res,()->{
            requireAdmin(req);
            Long id = recipeId(req);
            Recipe recipe = readBody(req,Recipe.class);
            recipe.setId(id);
            Recipe saved = Services.recipe().update(Services.recipe().ownerOf(id),recipe);
            OperationLog.record(req,"管理配方","配方#"+id,"已更新");
            return saved;
        });
    }

    @Override
    protected void doDelete(HttpServletRequest req,HttpServletResponse res) {
        handle(req,res,()->{
            requireAdmin(req);
            Long id = recipeId(req);
            Services.recipe().delete(Services.recipe().ownerOf(id),id);
            OperationLog.record(req,"删除配方","配方#"+id,"成功");
            return null;
        });
    }
}
