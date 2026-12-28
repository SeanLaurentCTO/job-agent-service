package com.jobagent.analysis.service;

import com.jobagent.analysis.AnalysisException;
import com.jobagent.analysis.model.AnalysisVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 岗位分析服务。
 *
 * @author Sean
 * @date 2026/12/28
 */
public interface AnalysisService {

    /**
     * 检查上传的岗位表并在后台开始分析，不等待结果。
     *
     * @param file 上传的文件
     * @return 分析编号
     * @throws AnalysisException 文件有问题，或同时进行的分析过多
     */
    String submitExcel(MultipartFile file);

    /**
     * 检查粘贴的招聘文字并在后台开始分析，不等待结果。
     *
     * @param text 招聘文字
     * @return 分析编号
     * @throws AnalysisException 文字为空或过长，或同时进行的分析过多
     */
    String submitText(String text);

    /**
     * 查询进度和结果。
     *
     * @param id 分析编号
     * @return 当前进度；结束后包含岗位和条件
     * @throws AnalysisException 编号不存在或已清除
     */
    AnalysisVO getAnalysis(String id);
}
