package com.flavorlogic.module.ai.model;

/** IDs only. The server resolves ownership and all reference data. */
public final class ResearchQuestion {
    public Long taskId;
    public Long documentId;
    public Integer fdcId;
    public String question;
    public String previousQuestion;
}
