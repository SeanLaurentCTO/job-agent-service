package com.jobagent.analysis.controller;

import com.jobagent.analysis.model.AnalysisVO;
import com.jobagent.analysis.model.SubmitVO;
import com.jobagent.analysis.model.TextDTO;
import com.jobagent.analysis.service.AnalysisService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 岗位分析接口。
 *
 * @author Sean
 * @date 2026/12/28
 */
@RestController
@RequestMapping("/api/analyses")
public class AnalysisController {

    private final AnalysisService analysisService;

    public AnalysisController(AnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @PostMapping("/excel")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SubmitVO submitExcel(@RequestParam("file") MultipartFile file) {
        return new SubmitVO(analysisService.submitExcel(file));
    }

    @PostMapping("/text")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SubmitVO submitText(@RequestBody TextDTO request) {
        return new SubmitVO(analysisService.submitText(request.text()));
    }

    @GetMapping("/{id}")
    public AnalysisVO getAnalysis(@PathVariable("id") String id) {
        return analysisService.getAnalysis(id);
    }
}
