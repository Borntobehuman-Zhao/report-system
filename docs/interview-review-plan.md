# 八股复习节奏（每日 15 分钟）

> 依据：语雀「Java架构师之路」知识库（45 篇 / 8.1 万字，2023 年整理）+ 收藏《Java 8 Gu 3》（Hollis，1370 篇）。
> 用法：**每天开工前 15 分钟 = 5 分钟看考点 + 10 分钟合上讲**。先翻自己的笔记，缺的再去《Java 8 Gu 3》对应分类查一节；**不要通读**。
> 自己的笔记是 2023 年的，Spring Boot / JDK 版本相关内容留意是否过时。

## 一、现状盘点

### 已整理（复习即可，不必重学）

| 主题 | 已有文档 |
|---|---|
| Java 基础 | Java泛型、Java注解、Java集合、JavaNIO、Map集合、List集合 |
| JVM | Java内存结构、垃圾回收机制、G1、CMS、双亲委派机制、Java编译到执行的过程、JVM调优 |
| Spring | Spring基础、SpringMVC、SpringBean生命周期、SpringBoot自动配置 |
| MySQL | MySQL索引、MySQL事务和锁机制和MVCC、MySQL调优 |
| Redis | Redis基础、Redis持久化、Redis主从架构、Redis分片集群、Redis与数据库的一致性 |
| 消息队列 | Kafka基础、使用Kafka会考虑什么问题、RabbiMQ可靠性投递 |
| 项目场景 | 如何定位线上问题、设计模式、系统需求多变如何设计、如何实现去重和幂等 |
| 简历要点 | 华为云开天 APaaS、数据分析平台、国资监管系统 |

### 缺口（对照《Java 8 Gu 3》33 个分类 + 面试高频）

| 优先级 | 缺口 | 说明 |
|---|---|---|
| **P0** | **Java 并发** | 搜"线程池" 0 结果，完全空白。线程池 / synchronized / volatile / CAS / AQS / ThreadLocal / ConcurrentHashMap |
| **P0** | **网络** | TCP 握手挥手、TIME_WAIT、HTTP/HTTPS —— 完全空白 |
| **P1** | 分布式 / 微服务 | 分布式锁、分布式事务、限流熔断（项目用了 Nacos 可结合） |
| **P1** | MySQL 分库分表 / 主从 | 只有索引和事务 |
| **P1** | Spring 事务 | 有 Spring 基础，没单独整理事务（传播、失效） |
| P2 | RocketMQ、MyBatis、HashMap 源码、Java 8 特性 | 顺带看 |

---

## 二、W4（12-21 → 12-27）：Java 并发

> 参考：《Java 8 Gu 3》「Java并发」分类。全部是缺口，需要看新内容。

### 12-21 线程池

- 为什么用线程池：降低资源消耗（复用线程）/ 提高响应速度 / 提高可管理性
- `ThreadPoolExecutor` 7 个参数：`corePoolSize`、`maximumPoolSize`、`keepAliveTime`、`unit`、`workQueue`、`threadFactory`、`handler`
- 提交任务后的执行流程：核心线程 → 队列 → 非核心线程 → 拒绝策略
- 4 种拒绝策略：AbortPolicy（抛异常）、CallerRunsPolicy（调用者执行）、DiscardPolicy（丢弃新任务）、DiscardOldestPolicy（丢最老的）
- 常见线程池（Fixed / Single / Cached / Scheduled）及 `Executors` 的坑（无界队列 OOM）
- 线程池大小怎么定：CPU 密集 N+1；IO 密集 2N 或按等待时间比例
- `execute` vs `submit`：返回值、异常处理（`submit` 异常被 Future 吞）
- 线程池监控：`getActiveCount` / `getQueue().size()` / `getCompletedTaskCount`；自定义 `ThreadFactory` 命名
- 对照项目：Hikari 连接池参数（`maximumPoolSize` / 连接超时）；W2D5 结论"线程数 ≠ 数据库并发数"

### 12-22 synchronized

- 用法：修饰实例方法 / 静态方法 / 代码块
- 原理：`monitorenter` / `monitorexit`，对象头 Mark Word
- 锁升级：无锁 → 偏向锁（JDK15 起废弃）→ 轻量级锁（CAS 自旋）→ 重量级锁（互斥量）
- 可重入怎么实现（计数器）
- 与 `ReentrantLock` 的区别：可中断、公平锁、条件队列、锁绑定条件
- 锁优化：锁消除、锁粗化、自适应自旋
- 对比 `volatile`：原子性 vs 可见性

### 12-23 volatile / JMM

- JMM 三特性：原子性、可见性、有序性
- `volatile` 保证可见性、禁止指令重排；**不保证原子性**
- happens-before 规则（程序顺序、监视器锁、volatile 变量、线程启动/终止、传递性）
- 双重检查单例（DCL）为什么需要 `volatile`（指令重排）
- 内存屏障：LoadLoad / StoreStore / LoadStore / StoreLoad
- 与 `synchronized` 的区别

### 12-24 CAS / 原子类 / ABA

- CAS 原理：`Unsafe.compareAndSwapInt`、CPU `cmpxchg`
- 三大问题：ABA（`AtomicStampedReference` / `AtomicMarkableReference`）、循环开销大、只能保证一个变量
- 原子类：`AtomicInteger`、`AtomicIntegerArray`、`AtomicReference`、`LongAdder`（分段累加为什么快）
- 乐观锁 vs 悲观锁
- **对照项目**：`casStatus`（`update ... where id=? and biz_status=?`）就是数据库层的 CAS；W4 幂等键与唯一索引

### 12-25 AQS / ReentrantLock

- AQS 核心：`state`（volatile int）+ CLH 双向队列 + 模板方法
- 独占模式 vs 共享模式
- `ReentrantLock`：`lock` / `unlock` / `tryLock` / `lockInterruptibly`；公平 vs 非公平（`tryAcquire` 差异）
- `Condition`（`await` / `signal`）
- `CountDownLatch` / `Semaphore` / `CyclicBarrier` 区别（项目并发测试用了 `CountDownLatch`）
- `ReentrantReadWriteLock`

### 12-26 ThreadLocal / ConcurrentHashMap / COW

- `ThreadLocal`：`ThreadLocalMap`（key 弱引用、value 强引用）→ 内存泄漏原因 + `remove()`
- `InheritableThreadLocal`；线程池场景的 `TransmittableThreadLocal`
- `ConcurrentHashMap`：JDK7 分段锁 vs JDK8 CAS + synchronized + 红黑树；`get` 为什么无锁（volatile）；`size` 怎么算
- `CopyOnWriteArrayList`：写时复制、适合读多写少、缺点
- `Vector` / `Hashtable` 为什么过时

### 12-27 自测 5 题（合上笔记讲）

1. 线程池 7 个参数 + 提交任务后的执行流程
2. synchronized 锁升级的完整过程
3. volatile 能保证原子性吗？为什么？举一个需要 volatile 的场景
4. CAS 的 ABA 是什么？怎么解决？和数据库 CAS 的关系
5. AQS 一句话原理 + `CountDownLatch` 怎么用

---

## 三、W5（12-28 → 1-3）：MySQL + 网络

### 12-28 MySQL 事务 / 隔离级别 / MVCC

- ACID；四种隔离级别；脏读 / 不可重复读 / 幻读
- RR 下怎么解决幻读（MVCC + 间隙锁）
- MVCC：undo log 版本链 + ReadView（`m_ids`、`min_trx_id`、`max_trx_id`、`creator_trx_id`）
- RC 与 RR 生成 ReadView 的时机差异
- 当前读 vs 快照读（**项目 W2 已踩过**：`update` 是当前读）
- 大事务的害处
- 参考：已有笔记《MySQL事务和锁机制和MVCC》

### 12-29 MySQL 索引

- B+ 树 vs B 树 vs 哈希（为什么用 B+）
- 聚簇索引 vs 二级索引（回表）
- 最左前缀、覆盖索引、索引下推（ICP）
- 索引失效场景（函数、隐式类型转换、`like '%x'`、`or`、`is null`…）
- 联合索引怎么设计
- 唯一索引和普通索引选哪个
- 参考：已有笔记《MySQL索引》

### 12-30 慢 SQL / explain

- explain 字段：`type`、`key`、`rows`、`Extra`（Using index / Using where / Using filesort / Using temporary）
- 深翻页优化（延迟关联 / 游标）
- 慢查询日志、执行计划分析
- 子查询 / join 优化
- 参考：已有笔记《MySQL调优》；**W6 会用 10 万行 + EXPLAIN 实战**

### 12-31 分库分表 / 主从

- 垂直拆分 vs 水平拆分
- 分片键选择；跨库分页、跨库 join 的问题
- 全局 ID（雪花算法）
- 主从复制原理（binlog → relay log）、读写分离、主从延迟
- 什么时候**不该**分库分表（先索引、缓存）
- 参考：《Java 8 Gu 3》「分库分表」

### 01-01 TCP

- 三次握手、四次挥手（为什么 3 次 / 4 次）
- 为什么 `TIME_WAIT` 等 2MSL
- 半连接队列 / SYN 攻击
- TCP 怎么保证可靠：序列号、确认、重传、滑动窗口、拥塞控制
- 粘包 / 拆包
- UDP 与 TCP 的区别
- 参考：Java 8 Gu 3 无网络分类 → 用网络文章补

### 01-02 HTTP / HTTPS

- 请求方法、状态码（常用 2xx / 3xx / 4xx / 5xx）
- HTTP/1.1 keep-alive、HTTP/2 多路复用、HTTP/3 QUIC
- HTTPS：TLS 握手、对称 + 非对称加密、证书校验
- Cookie / Session / Token / JWT
- 跨域（CORS）

### 01-03 自测

1. RR 隔离级别下 MVCC 怎么避免不可重复读？当前读又靠什么
2. 联合索引 (a,b,c)，`where b=1` 走索引吗？为什么
3. explain 里 `Using filesort` 说明什么？怎么优化
4. TCP 为什么要三次握手、四次挥手
5. HTTPS 握手过程，哪一步用了对称加密

---

## 四、W6（1-4 → 1-10）：JVM + Spring + 分布式

### 01-04 JVM 内存结构

- 堆 / 方法区 / 虚拟机栈 / 本地方法栈 / 程序计数器
- 堆分代：Eden / S0 / S1 / Old
- 对象创建过程、对象头、指针压缩
- OOM 类型：堆 OOM / Metaspace / StackOverflow / DirectBuffer
- 参考：已有笔记《Java内存结构》

### 01-05 GC

- 可达性分析、GC Roots
- 回收算法：标记清除 / 复制 / 标记整理 / 分代
- 收集器：Serial、Parallel、CMS（三色标记、写屏障、浮动垃圾）、G1（Region、SATB、可预测停顿）
- Minor GC / Full GC 触发条件
- JVM 参数（Xms/Xmx/Xmn/MetaspaceSize/GC 日志）
- 参考：已有笔记《垃圾回收机制》《G1》《CMS》《JVM调优》

### 01-06 类加载

- 类加载过程：加载 / 验证 / 准备 / 解析 / 初始化
- 双亲委派机制、为什么需要、怎么打破（SPI、Tomcat）
- 类加载器：Bootstrap / Platform / App / 自定义
- 什么时候触发初始化（new、静态字段、反射）
- 参考：已有笔记《双亲委派机制》《Java编译到执行的过程》

### 01-07 Spring Bean 生命周期 / 循环依赖

- Bean 生命周期：实例化 → 属性填充 → Aware → BeanPostProcessor before → 初始化（`@PostConstruct` / `afterPropertiesSet` / init-method）→ BeanPostProcessor after → 销毁
- 循环依赖：三级缓存（`singletonObjects` / `earlySingletonObjects` / `singletonFactories`）
- 为什么需要第三级（AOP 代理）
- 解决不了的循环依赖：构造器、prototype、`@Async`
- **对照项目**：W3 的 `@Lazy` 循环依赖（FillService → RuntimeService → Engine → Configurer → Listener）
- 参考：已有笔记《SpringBean生命周期》

### 01-08 Spring 事务

- `@Transactional` 原理（AOP 代理）
- 传播行为 7 种（REQUIRED、REQUIRES_NEW、NESTED…）
- 失效场景：自调用、private、非 public、异常被吞、`rollbackFor`、类未被 Spring 管理
- **对照项目**：W2 的自调用实验（`@Transactional` 加在内部方法无效）
- 大事务与锁

### 01-09 分布式锁 / 分布式事务

- 分布式锁：Redis（SETNX + 过期、Redisson 看门狗、可重入）、Zookeeper（临时顺序节点）、MySQL 唯一索引
- 分布式锁的坑：锁过期业务没完、误删别人的锁、主从切换丢锁
- 分布式事务：2PC/3PC、TCC、**本地消息表（outbox）**、最大努力通知、Seata AT
- **对照项目**：W4 的 outbox 就是本地消息表；CAS 为什么比分布式锁更合适
- 参考：《Java 8 Gu 3》「分布式」

### 01-10 限流 / 熔断 / 降级 + 注册中心

- 限流算法：计数器、滑动窗口、漏桶、令牌桶
- 熔断状态机：关闭 → 打开 → 半开
- 降级策略
- 注册中心（Nacos）：注册发现、心跳、健康检查、配置中心
- CAP / BASE
- 参考：《Java 8 Gu 3》「高可用」+ 项目 Nacos 使用

---

## 五、W7（1-11 → 1-17）：Redis + MQ + 项目场景 + 模拟面试

### 01-11 Redis 基础 / 持久化

- 数据类型及底层：String（SDS）、List（quicklist）、Hash（listpack）、Set、ZSet（skiplist）
- 单线程为什么快（纯内存 + IO 多路复用 + 无上下文切换）
- 持久化：RDB、AOF、混合
- 过期删除：惰性 + 定期；内存淘汰 8 种策略
- 参考：已有笔记《Redis基础》《Redis持久化》

### 01-12 缓存穿透 / 击穿 / 雪崩

- 穿透：查不存在的数据（布隆过滤器 / 缓存空值）
- 击穿：热点 key 过期（互斥锁 / 逻辑过期）
- 雪崩：大量 key 同时过期 / Redis 挂了（过期时间加随机、集群、熔断降级）
- 布隆过滤器原理与缺点（误判、不可删除）
- 参考：已有笔记《如何实现去重和幂等》提到布隆过滤器

### 01-13 缓存与数据库一致性

- Cache Aside：先更新 DB 再删缓存 / 先删缓存再更新 DB
- 为什么"删缓存"而不是"更新缓存"
- 延迟双删、binlog 订阅（Canal）
- 最终一致性 vs 强一致
- 参考：已有笔记《Redis与数据库的一致性》

### 01-14 MQ 可靠性

- 消息丢失三处：生产者、Broker、消费者
- 生产者确认（RabbitMQ confirm、Kafka acks）
- Broker 持久化；消费者手动 ack
- 重复消费与幂等消费（唯一键、去重表）
- 消息顺序、消息堆积
- 参考：已有笔记《RabbiMQ可靠性投递》《Kafka基础》《使用Kafka会考虑什么问题》

### 01-15 幂等 / 去重（用 W4 更新旧笔记）

- 幂等 vs 去重（已有笔记《如何实现去重和幂等》）
- 实现方式：唯一索引、状态机 CAS、token、去重表
- **结合 W4**：`batch_no = RPT_{fillDataId}_{yyyyMMdd}` 确定性幂等键；outbox；补偿任务
- 超时重试为什么不重复上报（3 分钟口述）
- 更新旧笔记：把 outbox / 唯一索引 / CAS 三层补进去

### 01-16 项目场景

- 如何定位线上问题（已有笔记）
- 设计模式（已有笔记）
- 需求多变如何设计（已有笔记）
- 项目里的设计：状态机、CAS、Flowable 解耦、outbox
- 简历里的 3 个项目怎么讲

### 01-17 模拟面试

- 3 段口述稿（状态机 + 并发 / Flowable / 幂等 + outbox）
- 每段追问 3 个"为什么不是另一种做法"

---

## 六、每日打卡表

```
W4 12-21 [ ] 12-22 [ ] 12-23 [ ] 12-24 [ ] 12-25 [ ] 12-26 [ ] 12-27 [ ]
W5 12-28 [ ] 12-29 [ ] 12-30 [ ] 12-31 [ ] 01-01 [ ] 01-02 [ ] 01-03 [ ]
W6 01-04 [ ] 01-05 [ ] 01-06 [ ] 01-07 [ ] 01-08 [ ] 01-09 [ ] 01-10 [ ]
W7 01-11 [ ] 01-12 [ ] 01-13 [ ] 01-14 [ ] 01-15 [ ] 01-16 [ ] 01-17 [ ]
```
