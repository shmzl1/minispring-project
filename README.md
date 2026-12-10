# MiniSpring 综合大作业

本项目包含容器、两个内存业务应用及独立测试模块。初始 main 提供可编译的协作接口、运行时注解及数据类型。实现范围为任务书全部必做内容、选做 A 命令模式及选做 B 组件自动扫描。

| 模块 | 用途 | Maven 依赖 |
|---|---|---|
| minispring-core | 容器、DI、作用域、生命周期、AOP 与访问统计 | 仅 JDK |
| demo-venue | 场地登记及模拟通知 | core |
| demo-library | 图书借还、事件、通知及命令队列 | core |
| minispring-tests | JUnit 5 框架与集成测试 | core、两个 demo、JUnit Jupiter（test scope） |

## 构建

在含父 pom.xml 的项目根目录执行。需要 JDK 21（含 javac）和 Maven 3.9；JUnit Jupiter 5.11.4 由 Maven 解析。在本机 PowerShell 可先执行 `$env:JAVA_HOME = 'D:\Android\jbr'`，其他机器将 JAVA_HOME 指向各自的 JDK 21。

```powershell
mvn -version
mvn clean verify
```

**初始化实测（2026-12-09）**：Windows 11，Maven 3.9.16 实际使用 JetBrains JDK 21.0.10。父工程及四个子模块全部 SUCCESS，最终 BUILD SUCCESS。四个子模块的 Surefire 均报告 No tests to run，实际执行 0 项。当前只有共享契约，业务演示、验收测试与相应运行命令在实现合入后补齐。

## 从共同 main 开发

取得私有仓库访问权后克隆，从 origin/main 建自己的分支。以下以 A 为例，B、C、D 将最后一条的分支名替换为表中对应名称。

```powershell
git clone https://github.com/shmzl1/minispring-project.git
cd minispring-project
git switch -c feat/container-di-scan origin/main
```

| 成员 | 工作与 Issue | 建议分支 |
|---|---|---|
| A 黄钧（组长） | [#1 注册、查找、依赖注入与组件扫描](https://github.com/shmzl1/minispring-project/issues/1)；最终合并和打包 | feat/container-di-scan |
| B 刘子恒 | [#2 AOP、访问统计与场地登记](https://github.com/shmzl1/minispring-project/issues/2) | feat/aop-metrics-venue |
| C 唐丞杰 | [#3 作用域、生命周期、借阅成功事件与短信适配](https://github.com/shmzl1/minispring-project/issues/3) | feat/scope-lifecycle-notification |
| D 吴越 | [#4 图书借还与命令队列](https://github.com/shmzl1/minispring-project/issues/4) | feat/library-workflow-commands |

按功能完成情况向 main 提 PR 并关联 Issue；依赖组件合入后运行对应集成测试。包名、接口归属、创建与发布顺序及逐项验收预期见[阶段一设计与测试计划](docs/design-test-plan.md)。

## 业务验收

在项目根目录运行与业务对应的 JUnit 测试。

```powershell
# 场地登记与容器装配
mvn -pl minispring-tests -am "-Dtest=VenueServiceTest,VenueContainerIntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false" test

# 借阅事件、邮件与短信
mvn -pl minispring-tests -am "-Dtest=BorrowNotificationTest,SmsNoticeAdapterTest,LibraryNotificationIntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
```

场地容器测试需要 A 的容器和 C 的作用域。图书借阅联调还需要 D 的借阅流程以及 B 的 JDK 代理和统计装饰器。单独检出功能分支时，缺少前置实现的联调用例会在 Surefire 中标为跳过。C 的验收映射和完整联调步骤见[唐丞杰交付说明](docs/tang-chengjie-delivery.md)。
