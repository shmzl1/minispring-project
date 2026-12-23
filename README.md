# MiniSpring 综合大作业

MiniSpring 是一个使用 JDK 21 实现的教学用 IoC/AOP 容器。场地登记和图书借阅两个内存应用已接入正式容器，包含任务书全部必做功能以及命令队列、组件自动扫描两项选做。

## 构建与验收

2026-12-23 在 Windows 11、Maven 3.9.16、JetBrains JDK 21.0.10 环境中运行 `mvn clean verify`，父工程和四个子模块均为 `SUCCESS`。Surefire 记录 **48 项执行、48 项通过，失败 0、错误 0、跳过 0**。

在 Windows PowerShell 中进入含父 `pom.xml` 的工程根目录。使用 JDK 21 和 Maven 3.9，确保 `JAVA_HOME` 与 `PATH` 中的 Java 指向同一 JDK。先核对下面两条版本命令都显示 Java 21，再运行构建。首次构建需要访问 Maven 依赖仓库。

```powershell
java -version
mvn -version
mvn clean verify
```

| 模块               | 职责与依赖                                                       | 实际执行 |
| ------------------ | ---------------------------------------------------------------- | -------: |
| minispring-project | 父 POM，聚合四个子模块                                           |        0 |
| minispring-core    | 定义注册、DI、作用域、生命周期、AOP 与访问统计；仅依赖 JDK       |        0 |
| demo-venue         | 场地登记与模拟通知，依赖 core                                    |        0 |
| demo-library       | 图书借还、成功事件、通知与命令队列，依赖 core                    |        0 |
| minispring-tests   | 独立测试工程，测试时引用 core、两个 demo 和 JUnit Jupiter 5.11.4 |       48 |

## 两套业务的运行命令

**场地登记**（4 项通过）。真实容器选择 `emailNotice`，连续获取返回同一个场地服务代理。登记 `A-801` 后保存 `A-801:教学楼 201`、登记数增加 1，并把回执 `场地已登记:A-801:教学楼 201` 发给小林。测试同时核对代理增强顺序。

```powershell
mvn -pl minispring-tests -am "-Dtest=VenueServiceTest,VenueContainerIntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false" clean test
```

**图书借阅**（13 项通过）。同一容器中学生、教师分别借阅两本可借图书，核对 14 天和 30 天的借期、两条记录、两次通知与审计，以及归还其中一本后的独立状态。邮件和短信装配测试核对写入与发布顺序、拒借后的通知和审计次数。`LibraryWorkflowTest` 另验归还重借与命令队列。

```powershell
mvn -pl minispring-tests -am "-Dtest=LibraryWorkflowTest,LibraryNotificationIntegrationTest,BorrowNotificationTest,SmsNoticeAdapterTest" "-Dsurefire.failIfNoSpecifiedTests=false" clean test
```

两组业务测试均属于全量 48 项。`surefire.failIfNoSpecifiedTests=false` 让没有匹配测试类的前置模块继续构建，也可能使筛选名写错时构建仍成功。每次运行后、下次 `clean` 前，请在 `minispring-tests/target/surefire-reports/` 核对本轮 `TEST-*.xml` 的类名与用例数。场地应有 2 个类，图书应有 4 个类。

## ar-EG 地区复验

在同一工程根目录运行以下命令，双引号将两个 JVM 属性一起传给 Surefire。

```powershell
mvn "-DargLine=-Duser.language=ar -Duser.country=EG" clean verify
```

本次 11 份 XML 的 `properties` 均记录 `user.language=ar` 和 `user.country=EG`。48 项全部通过，通知正文中的借期仍为 `14` 和 `30`。参数只对本次测试 JVM 生效。

## 验收项与自动化测试

| 测试类                             | 通过 | 任务书验收与关键断言                                                                                                                              |
| ---------------------------------- | ---: | ------------------------------------------------------------------------------------------------------------------------------------------------- |
| ContainerInjectionTest             |   10 | T01 名称与接口查找；T04 构造注入；T05 歧义；T06 限定名及类型；T07 循环全路径与失败恢复。另测重名、缺失依赖、零个或多个 public 构造器、关闭后获取  |
| ScopedBeansTest                    |  12 | T02、T03、T08 单例与原型身份、单例持有初次注入的原型、继承回调各一次、非法及多回调校验、逆序销毁与失败清理                                      |
| JdkProxyFactoryTest                |    4 | T09 正常调用顺序与执行次数；T10 原业务异常传播且两层退出；补充无接口增强报错、未标注方法绕过拦截器                                                |
| MetricsBeanFactoryTest             |    1 | T12 按名称和类型获取共两次成功、一次失败，快照为 3/2/1                                                                                            |
| VenueContainerIntegrationTest      |   3 | T11、T13、T14、V01–V02 连续两次按接口获取同一代理，快照 2/2/0；注入与按名再取后为 4/4/0，监控及邮件各执行一次                                  |
| VenueServiceTest                   |    1 | T14、V01 在通知回调中核对已保存的记录、接收者、回执内容与次数                                                                                     |
| LibraryWorkflowTest                |    5 | T15、L01–L05 两类借期、三种状态与归还；状态拒借时不计算借期。选做 A 验证入队无副作用，四条命令依次成功、失败、成功、成功，最终两条记录与两次成功事件 |
| BorrowNotificationTest             |   3 | T16 同步通知和审计、通知失败仍审计，另测 ar-EG 格式环境下借期仍使用 ASCII 数字                                                                  |
| SmsNoticeAdapterTest               |    2 | T17、L07、L08 第三方收件人、完整消息与调用次数；返回 false 时抛出可识别的通知异常                                                                 |
| LibraryNotificationIntegrationTest |   3 | T16、T18、L01–L04、L06–L07 邮件及短信装配各 1 项，同容器双书借还 1 项。记录先于事件，拒借没有新增通知或审计                                   |
| ComponentScanningTest              |   4 | 选做 B：目录扫描、延迟初始化、显式注册与扫描的初始化和代理行为一致，混合注册重名时整批拒绝                                                      |

图书规则 B01–B05 由 `LibraryWorkflowTest` 和 `LibraryNotificationIntegrationTest` 核对借期、状态、记录与归还。B06 由通知、审计及装配测试核对成功事件次数，B07 由真实容器验证接口代理与拦截轨迹。对已借出或维修中的图书，系统在计算借期前即拒绝请求，图书状态、借阅记录和成功事件数均保持不变。

## 实现边界

容器支持单线程、按需创建、唯一 public 构造器、singleton/prototype，以及面向业务接口的 JDK 动态代理。组件扫描限于指定包及子包的普通编译目录。业务数据保存在内存中，邮件和短信都由模拟组件处理。使用 `new MiniApplicationContext()` 即可装配实际作用域、代理和统计装饰器。

## 成员分工与贡献率

| 成员           | 功能与 Issue                                                                                        | 设计职责                                                                 | 对应测试                                                          | PR                                                       | 贡献率 |
| -------------- | --------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------ | ----------------------------------------------------------------- | -------------------------------------------------------- | -----: |
| A 黄钧（组长） | [#1 注册、查找、依赖注入与组件扫描](https://github.com/shmzl1/minispring-project/issues/1)           | Context 外观统一入口；工厂按定义构造 Bean，显式注册与扫描共用注册表      | T01、T04–T07；重名、构造器异常、选做 B 扫描与注入/初始化/代理    | [#5](https://github.com/shmzl1/minispring-project/pull/5) |    25% |
| B 刘子恒       | [#2 AOP、Bean 访问统计与场地登记](https://github.com/shmzl1/minispring-project/issues/2)             | JDK 代理与日志、计时拦截器链增强业务调用；BeanFactory 装饰器统计外部获取 | T09–T14、V01–V02，覆盖异常传播、计数与场地回执通知              | [#7](https://github.com/shmzl1/minispring-project/pull/7) |    25% |
| C 唐丞杰       | [#3 作用域、生命周期、借阅成功事件与短信适配](https://github.com/shmzl1/minispring-project/issues/3) | 作用域策略管理实例；观察者同步通知与审计；适配器转换短信接口与失败结果   | T02、T03、T08、T16、T17、L08，覆盖销毁顺序、事件次数与短信失败    | [#8](https://github.com/shmzl1/minispring-project/pull/8) |    25% |
| D 吴越         | [#4 图书借还与命令队列](https://github.com/shmzl1/minispring-project/issues/4)                       | 借阅模板协调状态转换、借期策略和写入后发布；命令对象调用借还接口         | T15、T18、L01–L07；选做 A 验证队列顺序、失败后继续和最终业务状态 | [#6](https://github.com/shmzl1/minispring-project/pull/6) |    25% |

四人贡献率合计 100%。个人定向测试依次为 14、9、20、8 项。唐丞杰与吴越的筛选都包含 `LibraryNotificationIntegrationTest` 的 3 项，按测试用例去重后共 48 项。[设计与测试计划](docs/design-test-plan.md) 记录模块边界、计算规则和执行路径。

个人交付说明：[黄钧](docs/huang-jun-delivery.md)（[PR #10](https://github.com/shmzl1/minispring-project/pull/10)）、[刘子恒](docs/liu-ziheng-delivery.md)、[唐丞杰](docs/tang-chengjie-delivery.md)、[吴越](docs/wu-yue-delivery.md)（[PR #9](https://github.com/shmzl1/minispring-project/pull/9)）。
