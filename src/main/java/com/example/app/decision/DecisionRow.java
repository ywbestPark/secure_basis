package com.example.app.decision;

public class DecisionRow {   // 응답에 내보낼 필드만. body 는 JSON 문자열
    public Long decisionId;
    public String title, body, ownerId, publicYn, createdAt, review;
}
