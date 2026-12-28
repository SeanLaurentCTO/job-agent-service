package com.jobagent.parsing.service;

import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.RequirementOutcome;
import java.util.List;

/**
 * 任职要求拆分服务。
 *
 * @author Sean
 * @date 2026/12/25
 */
public interface RequirementService {

    /**
     * 由 AI 把任职要求长文本拆成条件，并逐条核对原文。耗时较长，不得在数据库事务中调用。
     * 表格中已识别的学历直接作为条件返回。某一批调用失败时，只有这一批岗位的 problems 非空，其余不受影响。
     *
     * @param jobs 已提取的岗位
     * @return 每个岗位的条件和 token 用量
     */
    RequirementOutcome split(List<JobRow> jobs);
}
