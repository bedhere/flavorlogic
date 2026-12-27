package com.flavorlogic.module.reference;

import com.flavorlogic.common.servlet.BaseServlet;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

@WebServlet({"/api/food-reference","/api/admin/food-reference"})
public class ReferenceServlet extends BaseServlet {
    private final FoodReferences service=new FoodReferences();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse res) {
        handle(req,res,()->{
            requireUserId(req);
            Long history=longParam(req,"eventsFor");
            if (history!=null) return service.history(history);
            return service.view(param(req,"q",""), "1".equals(req.getParameter("links")));
        });
    }

    @Override protected void doPut(HttpServletRequest req, HttpServletResponse res) {
        handle(req,res,()->{
            long admin=requireAdmin(req).getId();
            return service.update(admin,readBody(req, FoodReferences.Change.class));
        });
    }
}
