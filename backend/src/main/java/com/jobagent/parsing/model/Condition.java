package com.jobagent.parsing.model;

import java.util.Set;

/**
 * 从任职要求中拆出的一个条件，已由代码核对过原文。
 *
 * @param type      条件类型，见 {@link #TYPES}
 * @param value     education 为 ASSOCIATE、BACHELOR、MASTER、DOCTOR；年限、年龄、毕业年份为数字；
 *                  workRights 为 CITIZEN、CITIZEN_OR_PR、NO_SPONSORSHIP；其余照抄原文
 * @param required  true 为必须满足；false 为优先条件，不能用于淘汰
 * @param relaxable 原文写明可以放宽
 * @param evidence  原文片段
 * @author Sean
 * @date 2026/12/25
 */
public record Condition(String type, String value, boolean required, boolean relaxable, String evidence) {

    /** 条件类型：学历 */
    public static final String EDUCATION = "education";

    /** 条件类型：专业 */
    public static final String MAJORS = "majors";

    /** 条件类型：工作年限 */
    public static final String EXPERIENCE = "experience";

    /** 条件类型：年龄上限 */
    public static final String MAX_AGE = "maxAge";

    /** 条件类型：毕业年份 */
    public static final String GRADUATE_YEARS = "graduateYears";

    /** 条件类型：证书、职称、职业资格 */
    public static final String CERTIFICATE = "certificate";

    /** 条件类型：政治面貌 */
    public static final String POLITICAL_STATUS = "politicalStatus";

    /** 条件类型：工作权利，值为下面三个常量之一 */
    public static final String WORK_RIGHTS = "workRights";

    /** 工作权利：须为公民 */
    public static final String CITIZEN = "CITIZEN";

    /** 工作权利：须为公民或永久居民 */
    public static final String CITIZEN_OR_PR = "CITIZEN_OR_PR";

    /** 工作权利：须已有工作许可，不提供担保 */
    public static final String NO_SPONSORSHIP = "NO_SPONSORSHIP";

    /** 允许的条件类型 */
    public static final Set<String> TYPES = Set.of(
            EDUCATION, MAJORS, EXPERIENCE, MAX_AGE, GRADUATE_YEARS, CERTIFICATE, POLITICAL_STATUS,
            WORK_RIGHTS);
}
