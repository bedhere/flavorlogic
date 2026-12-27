package com.flavorlogic.module.ai.model;

import com.flavorlogic.common.util.TextUtil;

/** A reference to a concrete stored measurement, document or calculation. */
public final class ResearchFact {
    public final String id;
    public final String title;
    public final String text;
    public final String url;

    public ResearchFact(String id, String title, String text, String url) {
        this.id=id;
        this.title=TextUtil.truncate(title,110);
        this.text=TextUtil.truncate(text,360);
        this.url=url;
    }
}
