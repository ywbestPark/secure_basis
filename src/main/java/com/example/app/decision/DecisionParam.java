package com.example.app.decision;

import com.example.app.data.*;

public class DecisionParam implements Scoped {
    public Long decisionId;
    public String title, body, publicYn;
    public int offset;
    private final CommonVO common = new CommonVO();
    @Override public CommonVO getCommon() { return common; }
}
