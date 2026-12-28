package com.jobagent.matching.service;

import com.jobagent.analysis.AnalysisException;
import com.jobagent.matching.model.MatchVO;
import com.jobagent.matching.model.ProfileDTO;

/**
 * 资格匹配服务。
 *
 * @author Sean
 * @date 2026/12/28
 */
public interface MatchService {

    /**
     * 按用户资料逐个判断岗位。只用规则计算，不调用模型，不保存资料。
     *
     * @param analysisId 分析编号
     * @param profile    用户资料，已校验
     * @return 每个岗位的结论、原因和原文
     * @throws AnalysisException 编号不存在，或分析没有成功完成
     */
    MatchVO listMatches(String analysisId, ProfileDTO profile);
}
