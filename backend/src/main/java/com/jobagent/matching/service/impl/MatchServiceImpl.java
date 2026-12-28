package com.jobagent.matching.service.impl;

import com.jobagent.analysis.AnalysisException;
import com.jobagent.analysis.model.AnalysisStatus;
import com.jobagent.analysis.model.AnalysisVO;
import com.jobagent.analysis.model.ErrorCode;
import com.jobagent.analysis.service.AnalysisService;
import com.jobagent.matching.JobMatcher;
import com.jobagent.matching.model.MatchVO;
import com.jobagent.matching.model.ProfileDTO;
import com.jobagent.matching.service.MatchService;
import org.springframework.stereotype.Service;

/**
 * 取出分析结果，交给规则逐个判断。
 *
 * @author Sean
 * @date 2026/12/28
 */
@Service
public class MatchServiceImpl implements MatchService {

    private final AnalysisService analysisService;

    public MatchServiceImpl(AnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @Override
    public MatchVO listMatches(String analysisId, ProfileDTO profile) {
        AnalysisVO analysis = analysisService.getAnalysis(analysisId);
        if (analysis.status() != AnalysisStatus.COMPLETED) {
            throw new AnalysisException(ErrorCode.ANALYSIS_NOT_READY);
        }
        return new MatchVO(analysis.jobs().stream().map(job -> JobMatcher.match(job, profile)).toList());
    }
}
