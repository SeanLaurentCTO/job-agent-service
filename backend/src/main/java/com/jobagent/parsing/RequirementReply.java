package com.jobagent.parsing;

import java.util.List;

/**
 * AI 返回的条件拆分结果，尚未核对。
 *
 * @author Sean
 * @date 2026/12/25
 */
public record RequirementReply(List<Item> items) {

    /** 一段文字的拆分结果，id 与请求中的编号对应。 */
    public record Item(int id, List<RawCondition> conditions) {
    }

    /** 一个未核对的条件。 */
    public record RawCondition(String type, String value, boolean required, String evidence) {
    }
}
