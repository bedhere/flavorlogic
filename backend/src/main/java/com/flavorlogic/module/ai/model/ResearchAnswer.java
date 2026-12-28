package com.flavorlogic.module.ai.model;

import java.util.ArrayList;
import java.util.List;

public final class ResearchAnswer {
    public String mode;
    public String answer;
    public String notice;
    public String model;
    public String nextStep;
    public Long taskId;
    public int elapsedMs;
    public List<ResearchFact> sources=new ArrayList<>();
    public transient int promptTokens;
    public transient int completionTokens;

    public List<String> suggestions = new ArrayList<>();
}
