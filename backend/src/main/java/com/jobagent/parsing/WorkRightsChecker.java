package com.jobagent.parsing;

import com.jobagent.parsing.model.Condition;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 核对工作权利条件。代码按整句独立归类，与 AI 的结果一致才采用；归不进三类的说法一律视为不确定，不猜测。
 *
 * @author Sean
 * @date 2026/12/28
 */
final class WorkRightsChecker {

    private static final String CITIZEN_WORDS = "\\bcitizen(s|ship)?\\b|公民(身份)?";
    private static final String FULL_RESIDENT_WORDS = "\\bpermanent resident(s)?\\b|\\bpermanent residen(ce|cy)\\b"
            + "|永久居民(身份)?|永久居留(权|身份)?|永居";
    private static final String RESIDENT_WORDS = FULL_RESIDENT_WORDS + "|\\bpr\\b";

    /** 单独的 PR 常指剪辑软件或公关，只有这些写法才算提到永久居民 */
    private static final String PR_STATUS = "\\b(be|hold|have|australian) (an? )?pr\\b|\\bpr (holders?|status|card)\\b"
            + "|(持有?|有|为)pr\\b|\\bpr(身份|持有)";

    /** 已有工作许可的说法 */
    private static final Pattern RIGHTS = Pattern.compile(
            "\\b(full |unrestricted |unlimited |valid |existing |current |legal )*"
            + "work(ing)? (rights?|authori[sz]ation|permits?)\\b"
            + "|\\brights? to (live and )?work\\b"
            + "|\\b(legally )?(authori[sz]ed|entitled|permitted|eligible|allowed) to (legally )?work\\b"
            + "|\\b(legally|lawfully) work\\b"
            + "|(合法|有效|完整|完全|不受限制?|无限制|的)*(工作权(利|(?![限重]))|工作许可证?|工作签证)|合法工作(的)?(权利|资格|身份)?");

    /** 明确不提供担保的说法 */
    private static final Pattern NO_SPONSORSHIP = Pattern.compile(
            "\\b(no|without)( (the|need|for|any|visa|employer|work|requiring|employment|company))* sponsorship\\b"
            + "|\\b(do not|does not|don't|doesn't|will not|won't|cannot|can't|can not|unable to|not able to|not)"
            + "( be able to| currently)*( (offer|provide|support))?( (any|visa|employer|work|employment))*"
            + " sponsor(ship)?( (visas?|applicants|candidates))*\\b"
            + "|\\b((visa|employer|work) )*sponsorship (is |will be )?(currently )?(unavailable|not (be )?(currently )?"
            + "(available|offered|provided|possible|supported))\\b"
            + "|(不能|无法|不会|不予|暂不|恕不|不|没有|无)(提供|支持|办理|接受|协助办理)?(任何)?(雇主|工作|就业)?(签证|工签)?(的)?(担保|赞助)"
            + "|(不能|无法|不会|不予|暂不|恕不|不)(提供|办理|协助办理)(工作)?(签证|工签)");

    /** 提到工作权利的词；宁可多认，结果只是需要用户核对 */
    private static final Pattern MENTION = Pattern.compile(CITIZEN_WORDS + "|" + FULL_RESIDENT_WORDS + "|" + PR_STATUS
            + "|" + RIGHTS
            + "|\\bpermanent(ly)? resid|\\bnon-?citizens?\\b|\\bvisas?\\b|\\bsponsor|\\bgreen card\\b|\\bimmigration\\b"
            + "|\\bright to\\b.{0,20}\\bwork\\b|\\bwork(ing)? (visa|entitlement|eligibility)|\\b(legally|lawfully)\\b"
            + "|\\bnationalit(y|ies)\\b|\\bnationals\\b|\\ban? [a-z]+ national\\b(?! [a-z])|\\bus persons?\\b"
            + "|\\b(australian|nz|us|uk|canadian|eu|singapore) residen|\\bresidents? (of|in)\\b"
            + "|\\b(security|baseline|nv1|nv2) (security )?clearance\\b"
            + "|国籍|外籍|[澳美英加]籍|绿卡|居留|签证|工签|工作准证|就业许可|就业准证|(雇主|工作)担保|不提供(任何)?担保");

    /** 除已识别的说法外还有这些词时，含义可能相反、有例外或更严格 */
    private static final Pattern UNCERTAIN = Pattern.compile(
            "\\b(no|not|non|never|neither|nor|unless|except|without|cannot|regardless|irrespective|any|waived?"
            + "|optional|temporary|refugees?|permanent|permanently|indefinite"
            + "|become|obtain|obtaining|eligible|exempt|exceptions?|if)\\b"
            + "|n't\\b|不|无|未|非|没有|除|任何|永久|长期|如果|若|例外|放宽|豁免|均可|皆可");

    private static final Pattern PREFERRED = Pattern.compile(
            "\\b(prefer(red|ably|ence)?|desirable|advantage(ous)?|a plus|bonus|nice to have)\\b|优先|优选|加分|为佳|者佳");
    private static final Pattern MANDATORY = Pattern.compile(
            "\\b(must|required?|requires|mandatory|essential|only|need|needs|have to|has to)\\b|必须|须|需|仅|只限|限");

    /** “工作权利：”之类的栏目名称，本身不是条件 */
    private static final Pattern HEADING = Pattern.compile("(^|(?<=[\\s:]))((work(ing)? rights?|work authori[sz]ation"
            + "|visa( status)?|citizenship( status)?|residency( status)?|工作权利|工作许可|签证|国籍)( requirements?|要求)?) ?: ?");
    private static final Pattern SENTENCE_END = Pattern.compile("[;。!?\\n]|\\.(?=\\s|$)");
    private static final Pattern CLAUSE_END = Pattern.compile("[,、]");

    private WorkRightsChecker() {
    }

    /** 核对一个条件；值或 required 与代码的判断不一致时返回 null。 */
    static Condition check(String value, boolean required, String evidence, String source) {
        String fragment = normalize(evidence).strip();
        List<String> parts = sentences(evidence).map(String::strip).filter(part -> !part.isEmpty()).toList();
        if (parts.size() > 1) {
            // 片段跨越多句时，必须是原文中连续的文字，且每句的要求都相同
            boolean agrees = compact(normalize(source)).contains(compact(fragment))
                    && parts.stream().allMatch(part -> check(value, required, part, source) != null);
            return agrees ? new Condition(Condition.WORK_RIGHTS, value.strip(), required, false, evidence.strip())
                    : null;
        }
        Requirement own = classify(fragment);
        if (own == null || !own.value().equals(value.strip())) {
            return null;
        }
        // 原文片段可能只截取了一半，因此还要看它所在的整句
        String compact = compact(fragment);
        boolean matches = sentences(source).filter(sentence -> compact(sentence).contains(compact))
                .map(WorkRightsChecker::classify)
                .anyMatch(new Requirement(own.value(), required)::equals);
        return matches ? new Condition(Condition.WORK_RIGHTS, own.value(), required, false, evidence.strip()) : null;
    }

    /** 片段本身能否得出该值。 */
    static boolean valueMatches(String value, String evidence) {
        Requirement requirement = classify(normalize(evidence));
        return requirement != null && requirement.value().equals(value);
    }

    /** 文字中提到工作权利、但没有对应条件的句子。 */
    static List<String> uncovered(String text, List<Condition> conditions) {
        return sentences(text).filter(WorkRightsChecker::mentions).filter(sentence -> {
            Requirement requirement = classify(sentence);
            return requirement == null || conditions.stream().noneMatch(condition ->
                    Condition.WORK_RIGHTS.equals(condition.type()) && condition.value().equals(requirement.value())
                            && condition.required() == requirement.required());
        }).map(String::strip).toList();
    }

    /** 文字是否提到工作权利，包括无法归类的说法。 */
    static boolean mentions(String text) {
        return MENTION.matcher(normalize(text)).find();
    }

    /** 归类一句话；含义不明确或混有其他说法时返回 null。 */
    private static Requirement classify(String sentence) {
        String text = HEADING.matcher(sentence).replaceAll("$1");
        boolean noSponsorship = NO_SPONSORSHIP.matcher(text).find();
        String rest = NO_SPONSORSHIP.matcher(text).replaceAll(" ");
        boolean resident = Pattern.compile(RESIDENT_WORDS).matcher(rest).find();
        rest = rest.replaceAll(RESIDENT_WORDS, " ");
        boolean rights = RIGHTS.matcher(rest).find();
        rest = RIGHTS.matcher(rest).replaceAll(" ");
        boolean citizen = Pattern.compile(CITIZEN_WORDS).matcher(rest).find();
        rest = rest.replaceAll(CITIZEN_WORDS, " ");
        if (MENTION.matcher(rest).find() || UNCERTAIN.matcher(rest).find()) {
            return null;
        }

        String value;
        if (citizen && !rights) {
            value = resident ? Condition.CITIZEN_OR_PR : Condition.CITIZEN;
        } else if (!citizen && !resident && (rights || noSponsorship)) {
            value = Condition.NO_SPONSORSHIP;
        } else {
            return null;
        }
        // 只有提到工作权利的每个分句都写了优先，才是优先条件
        boolean preferred = CLAUSE_END.splitAsStream(text).filter(clause -> MENTION.matcher(clause).find())
                .allMatch(clause -> PREFERRED.matcher(clause).find());
        if (preferred && MANDATORY.matcher(text).find()) {
            return null;
        }
        return new Requirement(value, !preferred);
    }

    private static Stream<String> sentences(String text) {
        return SENTENCE_END.splitAsStream(normalize(text));
    }

    /** 统一全半角、大小写和空格，保留换行；栏目名称后的换行视为同一句。 */
    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replace('’', '\'')
                .replaceAll("\\bu\\. ?s\\.( ?a\\.)?", "us").replaceAll("[\\h\\p{Zs}]+", " ")
                .replaceAll(" ?\\R\\s*", "\n").replaceAll(": ?\\n", ": ");
    }

    private static String compact(String text) {
        return text.replaceAll("\\s+", "");
    }

    /** 一句话中的工作权利要求。 */
    private record Requirement(String value, boolean required) {
    }
}
