package com.jobagent.matching.controller;

import com.jobagent.analysis.AnalysisException;
import com.jobagent.analysis.model.ErrorCode;
import com.jobagent.matching.model.MatchVO;
import com.jobagent.matching.model.ProfileDTO;
import com.jobagent.matching.service.MatchService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 资格匹配接口。
 *
 * @author Sean
 * @date 2026/12/28
 */
@RestController
@RequestMapping("/api/analyses")
public class MatchController {

    private static final int MAX_MAJOR_LENGTH = 100;
    private static final int MIN_YEAR = 1950;
    private static final int MAX_YEAR = 2100;

    private final MatchService matchService;

    public MatchController(MatchService matchService) {
        this.matchService = matchService;
    }

    @PostMapping("/{id}/matches")
    public MatchVO listMatches(@PathVariable("id") String id, @RequestBody ProfileDTO profile) {
        boolean majorTooLong = profile.major() != null && profile.major().length() > MAX_MAJOR_LENGTH;
        Integer year = profile.graduationYear();
        if (majorTooLong || year != null && (year < MIN_YEAR || year > MAX_YEAR)) {
            throw new AnalysisException(ErrorCode.INVALID_REQUEST);
        }
        return matchService.listMatches(id, profile);
    }
}
