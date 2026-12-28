package com.jobagent.matching.model;

import java.util.List;

/**
 * 全部岗位的匹配结果，与分析结果中的岗位顺序一致。
 *
 * @author Sean
 * @date 2026/12/28
 */
public record MatchVO(List<JobMatchVO> results) {
}
