package com.jobagent.parsing.service;

import com.jobagent.parsing.model.ParseOutcome;

/**
 * 粘贴文字解析服务。
 *
 * @author Sean
 * @date 2026/12/28
 */
public interface TextParseService {

    /**
     * 由 AI 从招聘文字中找出岗位，并核对原文。耗时较长，不得在数据库事务中调用。
     * 返回的岗位没有子表名，行号固定为 0；模型服务出错时抛出运行时异常。
     *
     * @param text 用户粘贴的文字
     * @return 提取结果和 token 用量；没有岗位时岗位列表为空
     */
    ParseOutcome parse(String text);
}
