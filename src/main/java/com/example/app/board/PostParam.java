package com.example.app.board;

import module java.base;
import com.example.app.data.*;

public class PostParam implements Scoped {
    public Long postId;
    public String title, content, categoryCd;
    public int offset;
    private final CommonVO common = new CommonVO();
    @Override public CommonVO getCommon() { return common; }
}
