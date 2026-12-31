package com.jobagent.parsing;

import com.jobagent.parsing.TextJobReply.Item;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.ExtractionResult.ReviewReason;
import com.jobagent.parsing.model.ExtractionResult.Status;
import com.jobagent.parsing.model.ParsePlan;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 把粘贴的文字按句编号，并核对 AI 找到的岗位。AI 只给出句子编号，要求原文由代码截取，因此不会被改写。
 *
 * @author Sean
 * @date 2026/12/28
 */
public final class TextJobExtractor {

    private static final String FIELD_REQUIREMENTS = "otherRequirements";
    private static final Pattern LINE = Pattern.compile("[^\\r\\n\\u2028\\u2029]+");
    private static final Pattern SENTENCE_BREAK = Pattern.compile(
            "(?<=[。；！？])|(?<=[;!?])\\s+|(?<=[A-Za-z)%]{2}\\.)\\s+(?=[A-Z])");
    private static final Pattern BLANK_LINE = Pattern.compile("\\R\\s*\\R");

    /** 写明适用于全部岗位的说法 */
    private static final Pattern FOR_ALL = Pattern.compile(
            "\\b(all|both|each|every|any) (of )?(the |these |our )?(\\w+ )?"
            + "(roles?|positions?|jobs?|vacanc(y|ies)|applicants?|candidates?|openings?|hires)\\b"
            + "|\\b(general|common|shared) (requirements?|criteria)\\b"
            + "|(所有|全部|以上|上述|各|每个)(的)?(招聘)?(岗位|职位|人员|应聘|考生)|(通用|共同|基本)(要求|条件)|均[须需要应为]",
            Pattern.CASE_INSENSITIVE);

    /** 泛指应聘者的说法，出现在最后一段时可能适用于全部岗位 */
    private static final Pattern APPLICANTS = Pattern.compile("\\b(applicants|candidates)\\b|应聘|报考|报名",
            Pattern.CASE_INSENSITIVE);

    private final String text;
    private final List<Segment> segments;

    public TextJobExtractor(String text) {
        this.text = text;
        this.segments = split(text);
    }

    /** 发给 AI 的内容，每句一行，编号从 1 开始。 */
    public String toMessage() {
        return IntStream.range(0, segments.size())
                .mapToObj(i -> "[" + (i + 1) + "] " + segments.get(i).text() + "\n").collect(Collectors.joining());
    }

    /** 核对 AI 的结果并生成岗位。名称在原文中找不到的岗位不返回。 */
    public ExtractionResult extract(TextJobReply reply) {
        List<Item> items = nonNull(reply.jobs());
        List<Job> jobs = new ArrayList<>();
        for (Item item : items) {
            String title = find(item.title());
            if (title != null) {
                jobs.add(new Job(title, find(item.employer()), find(item.location()), ids(item.requirements())));
            }
        }
        List<ReviewReason> reviewReasons = new ArrayList<>();
        if (jobs.size() < items.size()) {
            reviewReasons.add(new ReviewReason("有岗位的名称在原文中找不到，未提取",
                    "Some jobs were left out because their titles don't appear in the text."));
        }
        jobs.forEach(job -> job.requirements().addAll(ids(reply.shared())));
        // 只有一个岗位时，没有选中的要求必然属于它
        if (items.size() == 1 && jobs.size() == 1) {
            IntStream.range(0, segments.size()).filter(this::isRequirement)
                    .forEach(jobs.getFirst().requirements()::add);
        }

        Set<Integer> uncertain = findUncertain(jobs);
        List<JobRow> rows = new ArrayList<>();
        for (int i = 0; i < jobs.size(); i++) {
            rows.add(toRow(jobs.get(i), jobs, uncertain.contains(i)));
        }
        Status status = reviewReasons.isEmpty() && !rows.isEmpty() ? Status.PASSED : Status.NEEDS_REVIEW;
        return new ExtractionResult(status, List.of(), reviewReasons, List.of(), rows, List.of());
    }

    /** 找出要求可能归错或遗漏的岗位，返回岗位的下标。 */
    private Set<Integer> findUncertain(List<Job> jobs) {
        Set<Integer> uncertain = new TreeSet<>();
        Set<Integer> all = IntStream.range(0, jobs.size()).boxed().collect(Collectors.toCollection(TreeSet::new));
        int lastTitle = IntStream.range(0, segments.size()).filter(i -> !titledIn(i, jobs).isEmpty()).max().orElse(-1);
        Set<Integer> owners = Set.of();
        int ownerStart = 0;
        for (int i = 0; i < segments.size(); i++) {
            Set<Integer> titled = titledIn(i, jobs);
            if (!titled.isEmpty()) {
                owners = titled;
                ownerStart = i;
            }
            if (!isRequirement(i)) {
                continue;
            }
            int id = i;
            Set<Integer> assigned = all.stream().filter(job -> jobs.get(job).requirements().contains(id))
                    .collect(Collectors.toCollection(TreeSet::new));
            if (assigned.isEmpty()) {
                return all;
            }
            boolean forAll = isForAll(i, jobs);
            boolean detached = i > lastTitle
                    && BLANK_LINE.matcher(
                            text.substring(segments.get(ownerStart).end(), segments.get(i).start())).find();
            if (assigned.equals(all)) {
                // 夹在某个岗位中间、又没有写明适用于全部岗位的要求，可能是误当成了共用要求
                if (!forAll && !detached && !owners.isEmpty()) {
                    uncertain.addAll(all);
                    uncertain.removeAll(owners.size() == 1 ? owners : Set.of());
                    uncertain.removeAll(all.size() == 1 ? all : Set.of());
                }
                continue;
            }
            boolean maybeForAll = forAll || owners.isEmpty()
                    || detached && APPLICANTS.matcher(segments.get(i).text()).find();
            if (maybeForAll) {
                all.stream().filter(job -> !assigned.contains(job)).forEach(uncertain::add);
            } else if (!assigned.equals(owners)) {
                // 同名岗位分不清归属；一句话提到多个岗位时，各自的要求也分不开
                uncertain.addAll(owners);
                uncertain.addAll(assigned);
            } else if (owners.size() > 1) {
                uncertain.addAll(owners);
            }
        }
        return uncertain;
    }

    private boolean isRequirement(int id) {
        return RequirementGaps.mentionsRequirement(segments.get(id).text());
    }

    /** 该句或它所在的栏目标题是否写明适用于全部岗位。 */
    private boolean isForAll(int id, List<Job> jobs) {
        int heading = heading(id, jobs);
        return FOR_ALL.matcher(segments.get(id).text()).find()
                || heading >= 0 && FOR_ALL.matcher(segments.get(heading).text()).find();
    }

    /** 该句所在栏目的标题；没有时返回 -1。不越过其他岗位的名称。 */
    private int heading(int id, List<Job> jobs) {
        for (int i = id - 1; i >= 0; i--) {
            if (EnglishRules.isHeading(segments.get(i).text())) {
                return i;
            }
            if (!titledIn(i, jobs).isEmpty()) {
                return -1;
            }
        }
        return -1;
    }

    /** 句中出现名称的岗位；名称互相包含时只算最长的。 */
    private Set<Integer> titledIn(int id, List<Job> jobs) {
        String rest = EnglishRules.normalize(segments.get(id).text());
        Set<Integer> found = new TreeSet<>();
        List<String> titles = jobs.stream().map(job -> EnglishRules.normalize(job.title())).distinct()
                .sorted((a, b) -> b.length() - a.length()).toList();
        for (String title : titles) {
            Matcher matcher = EnglishRules.wordPattern(title).matcher(rest);
            if (matcher.find()) {
                rest = matcher.replaceAll("|");
                IntStream.range(0, jobs.size()).filter(i -> EnglishRules.normalize(jobs.get(i).title()).equals(title))
                        .forEach(found::add);
            }
        }
        return found;
    }

    private JobRow toRow(Job job, List<Job> jobs, boolean uncertain) {
        // 带上栏目标题，才能判断 “Nice to have” 之下的要求是否必须
        Set<Integer> ids = new TreeSet<>(job.requirements());
        job.requirements().stream().map(id -> heading(id, jobs)).filter(id -> id >= 0).forEach(ids::add);

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(ParsePlan.FIELD_TITLE, job.title());
        if (job.employer() != null) {
            fields.put(ParsePlan.FIELD_EMPLOYER, job.employer());
        }
        if (job.location() != null) {
            fields.put(ParsePlan.FIELD_LOCATIONS, job.location());
        }
        if (!ids.isEmpty()) {
            fields.put(FIELD_REQUIREMENTS, join(ids));
        }
        return new JobRow(null, 0, fields, null, null, null, Map.of(),
                uncertain ? List.of(RequirementGaps.UNSUPPORTED) : List.of(), List.of(), Set.of());
    }

    /** 相邻的句子连同中间的空白原样截取，不相邻的换行分开。 */
    private String join(Set<Integer> ids) {
        StringBuilder joined = new StringBuilder();
        int previous = -1;
        for (int id : ids) {
            Segment segment = segments.get(id);
            if (previous >= 0) {
                joined.append(previous == id - 1
                        ? text.substring(segments.get(previous).end(), segment.start()) : "\n");
            }
            joined.append(segment.text());
            previous = id;
        }
        return joined.toString();
    }

    /** 在原文中查找名称等短文字，返回原文的写法，只把连续空白和换行合并成一个空格；找不到时返回 null。 */
    private String find(String value) {
        String wanted = value == null ? "" : EnglishRules.normalize(value);
        if (wanted.codePoints().noneMatch(Character::isLetter)) {
            return null;
        }
        Matcher matcher = EnglishRules.wordPattern(wanted).matcher(EnglishRules.normalize(text));
        if (!matcher.find()) {
            return null;
        }
        String original = text.substring(originalIndex(matcher.start()), originalIndex(matcher.end()))
                .strip().replaceAll("\\s+", " ");
        // 一个字符展开成多个（如“㈱”）又只匹配到其中一部分时，原文没有对应的写法
        return EnglishRules.normalize(original).equals(matcher.group()) ? original : matcher.group();
    }

    /** 规范化后的位置对应的原文位置：规范化后不超过该长度的最长开头。 */
    private int originalIndex(int normalizedIndex) {
        int low = 0;
        int high = text.length();
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (EnglishRules.normalize(text.substring(0, middle)).length() <= normalizedIndex) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }

    private Set<Integer> ids(List<Integer> numbers) {
        return nonNull(numbers).stream().map(number -> number - 1).filter(id -> id >= 0 && id < segments.size())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list.stream().filter(Objects::nonNull).toList();
    }

    private static List<Segment> split(String text) {
        List<Segment> segments = new ArrayList<>();
        Matcher line = LINE.matcher(text);
        while (line.find()) {
            int start = line.start();
            Matcher end = SENTENCE_BREAK.matcher(text).region(line.start(), line.end())
                    .useTransparentBounds(true);
            while (end.find()) {
                add(segments, text, start, end.start());
                start = end.end();
            }
            add(segments, text, start, line.end());
        }
        return List.copyOf(segments);
    }

    private static void add(List<Segment> segments, String text, int start, int end) {
        String part = text.substring(start, end);
        if (!part.isBlank()) {
            segments.add(new Segment(part, start, end));
        }
    }

    /** 原文中的一句话及其位置。 */
    private record Segment(String text, int start, int end) {
    }

    /** 名称已核对的岗位，requirements 是句子下标，从 0 开始。 */
    private record Job(String title, String employer, String location, Set<Integer> requirements) {
    }
}
