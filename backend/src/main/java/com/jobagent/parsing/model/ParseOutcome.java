package com.jobagent.parsing.model;

/**
 * 一次 AI 解析的结果和用量。
 *
 * @param result           提取结果；状态不是 PASSED 时需要人工复核
 * @param attempts         提交方案的次数
 * @param interrupted      模型中途出错，且方案还没有通过校验；岗位可能不全
 * @param model            实际使用的模型
 * @param promptTokens     输入 token，多轮调用累计
 * @param completionTokens 输出 token，多轮调用累计
 * @author Sean
 * @date 2026/12/25
 */
public record ParseOutcome(
        ExtractionResult result,
        int attempts,
        boolean interrupted,
        String model,
        Integer promptTokens,
        Integer completionTokens) {
}
