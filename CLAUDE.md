# job-agent-service 项目规则

方案见 `progress-books/开发方案.md`，进度见 `progress-books/开发进度.md`。每完成一天的开发，同步更新进度文档。

## 优先级

后端代码偏向《阿里巴巴 Java 开发手册》。本文件的分层、命名和注释要求**优先于 ponytail 的精简原则**，不得以“多余”为由省略。本文件没有要求的抽象、配置和功能，仍按 ponytail 从简。

## 后端分层

先按业务模块分包，模块内再分层。只在有实际代码时才建包，不建空包。

```
com.jobagent.<模块>/
├── controller/    接收请求、校验参数、返回结果；只调用 service
├── service/       业务接口
│   └── impl/      业务实现和事务
├── dao/           MyBatis-Plus 的 Mapper；只访问数据库
└── model/         DO、DTO、VO，以及模块内的数据结构
```

- 调用方向：controller → service → dao，不得跨层或反向调用。
- 访问其他模块的数据时，调用对方的 service，不直接调用对方的 dao。
- DO 不得直接返回给前端，由 service 转换为 VO。
- `parsing/` 根包下的 `ExcelReader`、`PlanExtractor`、`ConditionChecker` 等类是通用解析组件，由 service 调用，不依赖 controller、service 和 dao。
- 分层用 ArchUnit 自动检查的工作，等项目功能完成后统一进行，开发阶段不做。

## 命名

| 类型 | 规则 | 例子 |
|---|---|---|
| 控制器 | `XxxController` | `JobController` |
| 业务接口、实现 | `XxxService`、`XxxServiceImpl` | `JobService`、`JobServiceImpl` |
| 数据访问 | `XxxMapper` | `SourceMapper` |
| 数据库实体 | `XxxDO`，`Xxx` 对应表名 | `SourceDO` |
| 传入数据、返回数据 | `XxxDTO`、`XxxVO` | `ProfileDTO`、`JobVO` |

- service 和 dao 的方法前缀：单个 `get`，多个 `list`，统计 `count`，新增 `save`，删除 `remove`，修改 `update`。MyBatis-Plus 自带的方法除外。

## 编码

- 每个类、接口、枚举和记录都写 Javadoc；顶层类型还要有 `@author` 和 `@date`（格式 `yyyy/MM/dd`）。
- 枚举值、接口方法都要有注释。注释说明用途和原因，不复述代码。
- DO、DTO、VO 的属性用包装类型，不设默认值；普通类要写 `toString`，record 自带则不用写。`toString` 不得输出密码等敏感信息。
- 新代码不使用魔法值，重复出现的字符串和数字提取为常量或枚举。
- 单行不超过 120 个字符，`if`、`for` 等必须使用大括号。
- 事务写在 service 实现类上；调用 AI 和下载文件不得放在事务内。

## 数据库

- 每张表都要有 `id`、`create_time`、`update_time`。开发方案第 7 节中的 `created_at`、`updated_at` 一律改用这两个名字。
- `create_time` 由数据库默认值生成。`update_time` 在 DO 上按 `SourceDO` 的写法配置；手写 SQL 或只用 Wrapper 更新时，必须自己设置 `update_time`。
- 唯一索引以 `uk_` 开头，普通索引以 `idx_` 开头。
- 布尔字段沿用 `enabled` 这类名称，不加 `is_` 前缀。
- 已执行过的 Flyway 脚本不得修改，变更一律新增脚本。

## 测试

- WSL 没有活动会话时会自动关机，数据库随之停止。测试期间要保持一个 WSL 会话，例如另开终端运行 `wsl`。
- 在项目根目录启动数据库：`wsl -e docker compose up -d --wait`
- 应用默认不连接数据库，只有 `db` profile 会连接。需要数据库的测试要加 `@ActiveProfiles("db")`，并先按上面的步骤启动数据库。
- 在 `backend` 目录运行：`mvn test`，不会调用模型。
- 用真实通义千问对照样本会产生费用，只在需要时运行：`mvn test "-Dtest=QwenSampleTest" "-Dqwen.samples=A-01,B-03"`，填 `all` 运行全部。拆分任职要求用 `"-Dtest=QwenRequirementTest" "-Dqwen.requirements=A-02"`，结果写入 `backend/target/requirements`。
- 不涉及模型的 `@SpringBootTest` 要设置占位 Key，写法见 `SourceMapperTest`。
- API Key 只放在 `backend/.env` 或环境变量中，不得写入代码、配置、日志和文档。
