# 唐丞杰 · Issue #3 交付说明

负责 MiniSpring 的单例与原型作用域、初始化与销毁回调，以及图书借阅成功事件、邮件通知和短信适配。 [Issue #3](https://github.com/shmzl1/minispring-project/issues/3)

## 设计与实现

| 模式 | 代码入口 | 设计取舍 |
|---|---|---|
| 策略 | `DefaultScopedBeans.get` | 按定义选择单例或原型策略。单例分别保存原始对象与对外引用，原型每次创建新对象。两种策略共用初始化和代理顺序。 |
| 观察者 | `DefaultBorrowEventPublisher.publish` | D 在写入借阅记录后发布一个事件。通知与审计监听器同步处理该事件。某个监听器失败时继续通知其余监听器，随后抛出首个异常。 |
| 适配器 | `SmsNoticeAdapter.send` | 保留 `NoticeSender` 和 `LegacySmsClient.pushText` 的公开签名。适配器转发收件人与完整消息，并把 `false` 转成 `NoticeDeliveryException`。邮件和短信各使用一套容器配置。 |

受管的回调必须是 public、无参、返回 void 的实例方法。单例在完成初始化并取得对外引用后才入缓存，关闭时按登记逆序清理原始对象。若初始化已经成功，但代理创建失败或创建期间发生关闭，立即销毁待登记的单例。清理异常附到原失败上。原型由调用方管理释放。通知发生在借阅记录写入后，通知失败时记录仍可查询。

## 最终验收

2026-12-23 在 Windows 11、JDK 21.0.10、Maven 3.9.16 和 JUnit Jupiter 5.11.4 下复测。在含父 `pom.xml` 的工程根目录用 PowerShell 运行以下命令。四个类分别执行 12、3、2、3 项，共 20 项通过，失败、错误、跳过均为 0。最后一个类的 3 项也包含在吴越的定向测试中。

```powershell
mvn -pl minispring-tests -am "-Dtest=ScopedBeansTest,BorrowNotificationTest,SmsNoticeAdapterTest,LibraryNotificationIntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false" clean test
```

新增回归验证了继承的公开回调、非法签名与多个回调的拒绝，以及单例持有初次注入的原型。通知采用 `Locale.ROOT` 固定借期数字。按 [README](../README.md) 的 ar-EG 命令复验全量 48 项，11 份报告中的测试 JVM 地区均为 ar-EG。双书用例核对两封邮件和两条审计记录，归还 B1 后 B2 仍为 BORROWED。

## 功能分支及早期联调记录

以下为早期联调记录，`-o` 依赖当时的本地缓存。在 Windows 11、Eclipse Adoptium JDK 21.0.7 和 Maven 3.9.16 上运行 `mvn -o -B clean verify`。C 分支单独构建时 19 项通过，缺少 A 或 D 的联调用例有 4 条跳过记录。与 A、D 发布的代码合起来构建后，42 项全部通过。

```text
C 分支
[WARNING] Tests run: 23, Failures: 0, Errors: 0, Skipped: 4
[INFO] BUILD SUCCESS

完整联调
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.118 s -- in edu.course.library.LibraryNotificationIntegrationTest
[INFO] Tests run: 42, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

## 验收映射

| 用例 | 实际验证 |
|---|---|
| T02、T03 | 单例复用同一真实 JDK 代理，原型每次得到独立代理。初始化先于代理创建。 |
| T08 | 销毁作用于原始单例，按逆序执行。覆盖重复关闭、单个回调失败后继续清理、代理失败清理、初始化期间关闭及非 public 回调报错。 |
| T16 | 从容器获取真实借阅代理。成功后监听器能读到已保存的记录，通知与审计各执行一次。在邮件与短信两套配置中，重复借阅和维修拒借均不增加记录、通知或审计事件。 |
| T17、L08 | 模拟第三方短信只接收一次指定收件人及完整消息。返回 `false` 时抛出可识别的通知失败异常。 |

## 个人总结

作用域既要管理业务拿到的引用，也要管理原始 Bean 的资源。复查时发现，初始化已经成功，代理仍可能失败，因此缓存提交和异常清理需要分别处理。用真实借阅入口同时检查记录、事件和通知，才能验证成功路径的顺序以及拒绝路径的副作用。

小组确认的个人贡献率为 25%。[PR #8](https://github.com/shmzl1/minispring-project/pull/8)
