package com.jobagent.matching.model;

/**
 * 用户填写的资料，都可以为空。只用于当次匹配，不保存、不写日志。
 *
 * @author Sean
 * @date 2026/12/28
 */
public record ProfileDTO(EducationLevel education, String major, Integer graduationYear, WorkRights workRights) {
}
