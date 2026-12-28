package com.jobagent.parsing.service;

import com.jobagent.parsing.model.ParseOutcome;
import java.io.File;
import java.io.IOException;

/**
 * 岗位表解析服务。
 *
 * @author Sean
 * @date 2026/12/25
 */
public interface ParseService {

    /**
     * 由 AI 分析表格结构并提取岗位。耗时较长，不得在数据库事务中调用。
     * 模型服务出错时，已提取到岗位就返回这些岗位，否则抛出运行时异常。
     *
     * @param file .xls 或 .xlsx 文件
     * @return 提取结果和 token 用量
     * @throws IOException 文件无法读取
     */
    ParseOutcome parse(File file) throws IOException;
}
