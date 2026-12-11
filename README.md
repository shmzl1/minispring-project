# MiniSpring 综合大作业

MiniSpring 是一个使用 JDK 21 实现的教学用 IoC/AOP 容器。场地登记和图书借阅两个内存应用已接入正式容器，包含任务书全部必做功能以及命令队列、组件自动扫描两项选做。

## 构建与验收

2026-12-11 在 Windows 11 上从合并后的 `origin/main` 干净检出，Maven 3.9.16 使用 JetBrains JDK 21.0.10。运行 `mvn clean verify` 后，父工程和四个子模块均为 `SUCCESS`。Surefire 记录 **43 项执行、43 项通过，失败 0、错误 0、跳过 0**。

在含父 `pom.xml` 的根目录运行。先用 `mvn -version` 确认 Java 版本为 21。本机 PowerShell 可用 `$env:JAVA_HOME = 'D:\Android\jbr'` 切换，其他机器请使用自己的 JDK 21 路径。

```powershell
mvn -version
mvn clean verify
```

| 模块 | 职责与依赖 | 实际执行 |
|---|---|---:|
| minispring-project | 父 POM，聚合四个子模块 | 0 |
| minispring-core | 定义注册、DI、作用域、生命周期、AOP 与访问统计；仅依赖 JDK | 0 |
| demo-venue | 场地登记与模拟通知，依赖 core | 0 |
| demo-library | 图书借还、成功事件、通知与命令队列，依赖 core | 0 |
| minispring-tests | 独立测试工程，测试时引用 core、两个 demo 和 JUnit Jupiter 5.11.4 | 43 |

## 两套业务的运行命令

**场地登记**（4 项通过）。真实容器选择 `emailNotice`，连续获取返回同一个场地服务代理。登记 `A-801` 后保存 `A-801:教学楼 201`、登记数增加 1，并把回执 `场地已登记:A-801:教学楼 201` 发给小林。测试同时核对代理增强顺序。

```powershell
mvn -pl minispring-tests -am "-Dtest=VenueServiceTest,VenueContainerIntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false" clean test
```

**图书借阅**（11 项通过）。两套真实容器分别装配模拟邮件和短信适配器，核对学生 14 天、教师 30 天、状态转换、拒借、归还重借、先写记录再发事件、通知和审计次数，并执行借还命令队列。

```powershell
mvn -pl minispring-tests -am "-Dtest=LibraryWorkflowTest,LibraryNotificationIntegrationTest,BorrowNotificationTest,SmsNoticeAdapterTest" "-Dsurefire.failIfNoSpecifiedTests=false" clean test
```

两条命令均包含 `clean`。筛选参数传给整个 Maven reactor，`surefire.failIfNoSpecifiedTests=false` 允许没有对应测试类的前置模块完成构建。运行结果以 `minispring-tests/target/surefire-reports/TEST-*.xml` 为准；运行完整构建后可查看全部 11 个测试类的报告。

## 验收项与自动化测试

| 测试类 | 通过 | 任务书验收与关键断言 |
|---|---:|---|
| ContainerInjectionTest | 10 | T01 名称与接口查找；T04 构造注入；T05 歧义；T06 限定名及类型；T07 循环全路径与失败恢复。另测重名、缺失依赖、零个或多个 public 构造器、关闭后获取 |
| ScopedBeansTest | 9 | T02 单例目标构造、初始化各一次并复用代理；T03 原型独立创建、初始化；T08 销毁原始目标、逆序清理、回调失败后继续、重复关闭 |
| JdkProxyFactoryTest | 4 | T09 正常调用顺序与执行次数；T10 原业务异常传播且两层退出；补充无接口增强报错、未标注方法绕过拦截器 |
| MetricsBeanFactoryTest | 1 | T12 按名称和类型获取共两次成功、一次失败，快照为 3/2/1 |
| VenueContainerIntegrationTest | 3 | T11 注入的接口引用仍为代理，按实现类获取报错；T13 递归注入不计数且保留作用域；T14、V01、V02 真实场地装配、通知及代理复用 |
| VenueServiceTest | 1 | T14、V01 在通知回调中核对已保存的记录、接收者、回执内容与次数 |
| LibraryWorkflowTest | 5 | T15、L01–L05 两类借期、三种状态与归还；拒借前不计算借期。选做 A 验证入队无副作用，四条命令依次成功、失败、成功、成功，最终两条记录与两次成功事件 |
| BorrowNotificationTest | 2 | T16 成功事件同步通知和审计；单个通知失败后仍执行审计并报告异常 |
| SmsNoticeAdapterTest | 2 | T17、L07、L08 第三方收件人、完整消息与调用次数；返回 false 时抛出可识别的通知异常 |
| LibraryNotificationIntegrationTest | 2 | T16、T18、L01–L04、L06–L07，邮件和短信各运行一次。借阅代理只执行业务一次，发布时记录可见，拒借后状态、记录、通知和审计数保持原值 |
| ComponentScanningTest | 4 | 选做 B：扫描指定包及子包，延迟创建，与显式注册共用注册表；真实容器中的 DI、初始化和代理一致，混合注册重名报错 |

本轮在同一台机器先组合四个原 PR，实测 42 项全部通过。最终 `LibraryWorkflowTest` 从 4 项增至 5 项，新增回归用例确保 BORROWED 和 MAINTENANCE 在调用借期策略前就被拒绝。其余测试类数量相同，场地、扫描及邮件/短信的联调断言已加强。

## 实现边界

容器支持单线程、按需创建、唯一 public 构造器、singleton/prototype，以及面向业务接口的 JDK 动态代理。组件扫描限于指定包及子包的普通编译目录。业务数据保存在内存中，邮件和短信都由模拟组件处理。使用 `new MiniApplicationContext()` 即可装配实际作用域、代理和统计装饰器。

## 四人功能分工

| 成员 | 功能 | 原 PR |
|---|---|---|
| A 黄钧（组长） | [#1 注册、查找、依赖注入与组件扫描](https://github.com/shmzl1/minispring-project/issues/1) | [#5](https://github.com/shmzl1/minispring-project/pull/5) |
| B 刘子恒 | [#2 AOP、Bean 访问统计与场地登记](https://github.com/shmzl1/minispring-project/issues/2) | [#7](https://github.com/shmzl1/minispring-project/pull/7) |
| C 唐丞杰 | [#3 作用域、生命周期、借阅成功事件与短信适配](https://github.com/shmzl1/minispring-project/issues/3) | [#8](https://github.com/shmzl1/minispring-project/pull/8) |
| D 吴越 | [#4 图书借还与命令队列](https://github.com/shmzl1/minispring-project/issues/4) | [#6](https://github.com/shmzl1/minispring-project/pull/6) |

最终合并、干净构建和打包属于小组收尾，不计入 A 的个人工作量。接口约定与初始验收计划见[阶段一设计与测试计划](docs/design-test-plan.md)。
