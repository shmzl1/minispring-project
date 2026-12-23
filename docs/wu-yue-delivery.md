# 吴越 · Issue #4 交付说明

负责图书借阅、归还和选做 A 命令队列。借还服务由 A 的容器装配，经 B 的接口代理调用，借阅成功后向 C 的事件发布器提交借阅信息。验收对应 T15、T18 和 L01–L07。[Issue #4](https://github.com/shmzl1/minispring-project/issues/4) · [PR #6](https://github.com/shmzl1/minispring-project/pull/6)

## 模式与关键方法

| 模式 | 代码入口 | 实现与取舍 |
|---|---|---|
| 状态 | `BookState.borrow`、`returnBook` | 三个枚举值共用默认的拒绝逻辑。`AVAILABLE` 只覆盖借出操作，`BORROWED` 只覆盖归还操作，`MAINTENANCE` 两者都拒绝。允许的操作返回下一状态。 |
| 策略 | `BorrowRule.loanDays` | 通过 `@Qualifier` 区分学生和教师策略，按 `BorrowerType` 选择 14 天或 30 天的借期。借期调整只涉及对应策略，图书状态仍按原规则转换。 |
| 模板方法 | `BorrowWorkflow.borrow`、`LibraryService.afterSuccess` | 用 `final` 固定读者校验、状态检查、借期计算、记录保存和成功回调的顺序。子类实现抽象步骤 `afterSuccess`，从同一条记录取出读者编号、身份、书号和借期，构造并发布一次事件。 |
| 命令 | `BorrowCommand.execute`、`ReturnCommand.execute`、`CommandQueue.executeAll` | 命令保存请求参数和 `LibraryOperations` 引用，出队时调用已有借还方法。队列按先进先出顺序执行，捕获单条命令的 `RuntimeException` 后记录原因并继续，最后返回本批次的结果列表。 |

以小林借阅 B1 为例，`BookState.borrow()` 先返回下一状态 `BORROWED`，此时馆藏仍标记为可借。学生策略给出 14 天后，`LibraryRepository.saveBorrowing` 才更新馆藏并追加记录。随后 `afterSuccess` 调用 `BorrowEventPublisher.publish`，监听器收到事件时就能查到这笔借阅。

状态检查拒绝借阅时，流程在写入前结束。若短信发送在写入后抛出异常，队列会将该命令标为失败，已保存的借阅记录和已借出状态仍然保留。

## 前置与复现

功能分支提交 `a7da653` 时，4 项独立测试通过。合并后，主分支补充了拒借顺序的回归用例，并接入真实容器、JDK 代理、邮件发送器和短信适配器。以下命令在含父 `pom.xml` 的工程根目录用 PowerShell 执行。

运行全部模块的构建与测试。

```powershell
mvn clean verify
```

单独复现图书借还、命令队列及通知联调。

```powershell
mvn -pl minispring-tests -am "-Dtest=LibraryWorkflowTest,LibraryNotificationIntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false" clean test
```

JUnit 报告位于 `minispring-tests/target/surefire-reports`。

## 最终验收

2026-12-23 在 Windows 11、JDK 21.0.10、Maven 3.9.16 和 JUnit Jupiter 5.11.4 下复测，完整构建 48 项通过。借还与命令 5 项、通知装配 3 项，共 8 项通过，失败、错误、跳过均为 0。通知装配的 3 项与唐丞杰的定向测试共享。全量和 ar-EG 复验命令见 [README](../README.md)。同容器用例让学生借 B1、教师借 B2，核对 14 天、30 天、两笔记录和两次通知与审计。归还 B1 后 B2 仍为 BORROWED。

## 早期主分支实测

2026-12-16 在 `main` 提交 `6c17963` 上，使用 Windows 11、Oracle JDK 25（编译目标 Java 21）和 Maven 3.9.16 复测。全项目 43 项通过，其中借还与队列 5 项、邮件和短信联调各 1 项。

```text
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.136 s -- in edu.course.library.LibraryNotificationIntegrationTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.017 s -- in edu.course.tests.LibraryWorkflowTest
[INFO] Tests run: 43, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

## 验收映射

| 用例 | 实测结果 |
|---|---|
| T15、L01–L05 | 学生借 14 天，归还后教师可再借 30 天。已借出或维修中的图书拒借，可借或维修中的图书拒还。拒绝后状态、记录数和成功事件数保持原值。 |
| T18、L06 | 按名称和接口取得同一个 JDK 代理。调用 `@Monitored` 标记的借阅方法，执行顺序为 `log-enter → timer-start → borrow-success → timer-end → log-exit`，产生一条记录和一次成功事件。 |
| T18、L07 | 模拟邮件和短信分别装配，收件人均为 `reader-1`。学生用例记录一封“借阅成功：图书 B1，借期 14 天”的邮件，教师用例记录一次“借阅成功：图书 B1，借期 30 天”的短信调用。每组各有一条审计记录，随后两次拒借均未增加通知和审计。 |
| 选做 A | 四条命令入队后 B1 仍为 `AVAILABLE`，记录和事件均为零。执行结果按原顺序返回，再次执行队列得到空列表。 |

在 `LibraryWorkflowTest.queueExecutesInOrderAndContinuesAfterRejection` 中，测试逐条核对命令及其结果，并在队列执行完毕后检查 B1 的最终状态、两条记录和两次成功事件。下表按状态转换规则列出每一步的状态。

| 顺序 | 请求 | 结果 | 执行后状态 |
|---|---|---|---|
| 1 | 小林借书 | 成功，借期 14 天 | `BORROWED` |
| 2 | 小张借同一本书 | 失败，原因包含 `BORROWED` | `BORROWED` |
| 3 | 归还图书 | 成功 | `AVAILABLE` |
| 4 | 吴老师借书 | 成功，借期 30 天 | `BORROWED` |

## 个人总结

假如队列在第二条命令失败后就停止，B1 最后仍是“已借出”。单看图书状态，这个错误很容易漏掉。我在测试中核对了四条命令的执行结果，又检查了两条记录和两次成功事件。第一笔是小林借 14 天，第二笔是吴老师借 30 天，这就能确认队列在拒借后继续完成了归还和再次借阅。

拒借时也有类似的问题。即使没有新增记录，程序仍可能多算了一次借期。主分支的回归用例把借期策略换成一旦调用就报错的实现，验证了流程在状态检查处停止。这两组测试让我更清楚地理解了失败处理的范围。一次拒借应当结束当前借阅流程，队列仍要继续处理下一条命令。

个人贡献率为 25%，与《MiniSpring 项目设计文档》第十二节的小组确认结果一致。
