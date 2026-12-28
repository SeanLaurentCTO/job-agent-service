package com.jobagent.parsing;

import java.util.List;

/**
 * AI 从粘贴文字中找到的岗位，尚未核对。
 *
 * @param jobs   岗位
 * @param shared 适用于全部岗位的要求的句子编号
 * @author Sean
 * @date 2026/12/28
 */
public record TextJobReply(List<Item> jobs, List<Integer> shared) {

    /** 一个岗位，requirements 是只属于该岗位的要求的句子编号。 */
    public record Item(String title, String employer, String location, List<Integer> requirements) {
    }
}
