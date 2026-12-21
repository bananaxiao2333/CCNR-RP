<div align="center">

<img src="src/main/resources/icon.png" width="128" height="128" alt="CCNR-RP 图标">

# CCNR-RP 角色扮演模组（Forge 1.20.1）

Forge 1.20.1 角色扮演模组，内置自定义主菜单。按 K 选择职业、编辑装备或武器并部署。

[![Release](https://img.shields.io/github/v/release/bananaxiao2333/CCNR-RP?label=Release&color=brightgreen)](https://github.com/bananaxiao2333/CCNR-RP/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/bananaxiao2333/CCNR-RP/build.yml?branch=main&label=Build)](https://github.com/bananaxiao2333/CCNR-RP/actions)
[![License](https://img.shields.io/github/license/bananaxiao2333/CCNR-RP?label=License)](LICENSE)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1-important)](https://www.minecraft.net)
[![Forge](https://img.shields.io/badge/Forge-47.2.0%2B-orange)](https://files.minecraftforge.net)

</div>

## 功能模块

当前版本 **2.35.0** 使用网络协议 **5**。客户端与服务端须同步升级。

| 系统 | 说明 | 设计文档 |
| --- | --- | --- |
| P1 阵营关系 | 敌对/中立/友好；阵营组批量声明 | [docs/02](docs/02-faction.md) |
| P2 职业与武器库 | 管理员从背包选择物品并按职业上架，部署时只发放已选条目并保留 NBT | [docs/03](docs/03-profession.md) |
| P3 角色管理 | 按职业部署、查询状态与死亡冷却 | [docs/04](docs/04-character.md) |
| P4 状态+遗体 | 掉线判死、遗体、冷却、状态机 | [docs/05](docs/05-status-corpse.md) |
| P5 经验系统 | 值班时间/任务行为/疏散方式 → 命令结算 → 等级 | [docs/06](docs/06-experience.md) |
| P6 事件系统 | 阶段时间点/条件触发；事件生命周期 | [docs/07](docs/07-event.md) |
| P7 动画系统 | 数据驱动表现层动画；出生/死亡/结局/事件钩子 | [docs/08](docs/08-animation.md) |
| P8 刷新框架 | 自刷新 + 复活波 + 屏幕右侧招募列表 | [docs/09](docs/09-spawn.md) |
| P15 模式编排 | 模式文件夹化 + 热切换 + 条件驱动阶段 | [docs/15](docs/15-模式编排与多模式设计.md) |
| P16 玩家属性 | 阵营属性（含 FirstAid 解耦适配），按阵营在管理面板编辑 | [docs/16](docs/16-玩家属性.md) |
| P17 自定义设定 | 全局变量（bool/number/text）+ 每变量预设值 + 整套预设方案；命令/GUI 双通道 CRUD | [docs/17](docs/17-自定义设定.md) |

> ▶ 完整玩家指南（安装 / K 键终端 / 全部指令 / 配置 / 常见问题）：[docs/10-使用指南.md](docs/10-使用指南.md)

## 特色亮点

- **三栏部署终端**（按 `K` 打开）。左栏选阵营，中栏选职业，右栏按武器、护甲、补给或工具筛选。切换分类会保留同职业的选择，同一槽位只能选一件。再点已选项可取消，「清空选择」取消全部。**部署会重置背包，未选即空装。**
- **职业武器库**。管理员主手拿好物品，进入「管理 → 职业」，选中职业并打开「武器库」，选择分类和槽位，点「从主手录入」。服务器保留物品、数量和 NBT。旧 `loadout` 不再读取或发放。升级步骤和配置示例见[职业与武器库](docs/03-profession.md)。
- **完整状态机**：观察 → 激活 → 部署 → 存活 → 死亡 → 冷却 → 复活；掉线判死、复活后强制旁观者、冷却锁定，均由服务端强制。
- **服务器素材中央下发**：阵营出场音乐与徽章图标全部由服务器控制，客户端进服按哈希自动增量下载缓存，无需手动分发。
- **部署入场电影**：先播 CMDCam 标题文字电影，动画完毕后再传送出生点；出场音乐按 **启动器指定 > 职业 > 阵营** 优先级解析。
- **Corpse 可选联动**：掉线判死 → 可搜刮遗体（未安装则降级原生死亡）；**死亡背包处置自洽**——原版在 `keepInventory=true`、死亡瞬间旁观、离线判死三类路径上都不会爆出背包，本 mod 显式补位清空（2.24.0）。
- **阵营属性（2.24.0）**：管理面板按阵营配置血量/护甲等属性（原版与 mod 属性同注册名同路径），部署时套用（出门即满状态）；FirstAid 等 mod 走**零编译依赖**的可选适配，未装不影响任何路径。
- **删除交互（2.25.1）**：管理面板所有删除统一为「右键条目 + 二次确认」（Esc/取消不落盘），删除按钮与右键同一入口；规范见 [docs/01-工程规范.md](docs/01-工程规范.md) §10.2。
- **界面视觉整备（2.24.1）**：全部 GUI 收敛到 `RpTheme` 单一令牌体系——浮层卡片 / 控件 / 遮罩 / 滚动条 / 徽章 / 列表行 / 下拉 / 补全浮层各有唯一画法，散落裸色值清零；同时修掉 K 面板部署确认「白底白字」不可读、各页签列表行悬停/斑马纹不一致、击杀者关系色与关系图不同源等问题。详见 [docs/14-界面主题设计.md](docs/14-界面主题设计.md)。
- **部署模式开关（2.26.14）**：管理面板「设置」页新增「部署后冒险模式」全局开关（`settings.json` 的 `deployAdventureMode`，**默认关闭**）。
  打开后所有部署入口（自部署 / 重新部署 / 刷新波 / 征召 / 复活波 / 首次入服自动部署）落位时一律下发**冒险模式**，
  在场玩家不能破坏/放置方块、也不能与方块交互（防拆图）；切换开关时**立即重放**到在线在场玩家（不必等重新部署），
  登录也会按当前开关纠正一次。只做生存↔冒险迁移，创造/旁观一律不碰。详见 [docs/09](docs/09-spawn.md) §4.4。
- 支持简体中文、繁体中文和英文，跟随游戏语言切换。

## 安装（客户端 + 服务端）

1. 在客户端和服务端的 `mods` 目录各放一份 `ccnr_rp-2.35.0.jar`。移出旧 RP 及单独安装的 CCNR-Menu，避免重复接管菜单。
2. 启动客户端后编辑 `config/ccnr_menu/menu.json`，可用 `/ccnr_menu reload` 重载。详见 [菜单与存档](docs/menu.md)。
3. 阵营与装备配置在服务端 `config/ccnr_rp/`，角色状态在各存档 `ccnr_rp/` 中按 UUID 区分。无需单独的数据服务或数据库。已有数据库用户需先用旧版导出文件。

## 配置

| 层 | 路径 | 内容 | 可编辑 |
| --- | --- | --- | --- |
| 调参 | `serverconfig/ccnr_rp-server.toml` | 冷却时长、招募超时、经验权重、等级曲线、tick 间隔 | 是 |
| 管理定义 | `config/ccnr_rp/factions.json` | 阵营 / 阵营组 / 关系 / 职业 / 武器库 `armory` | 是 |
| 管理定义 | `config/ccnr_rp/phases.json` | 游戏阶段表 | 是 |
| 管理定义 | `config/ccnr_rp/events.json` | 事件定义与触发器 | 是 |
| 管理定义 | `config/ccnr_rp/animations.json` | 动画序列 | 是 |
| 管理定义 | `config/ccnr_rp/spawn_waves.json` | 刷新波定义 | 是 |
| 运行时 | `world/ccnr_rp/` | 角色数据 / 经验账本（原子写，损坏保留 .bak） | 否 |

缺失或为空时自动回退内置默认值（`assets/ccnr_rp/defaults/`）。

## 指令（`/rp`）

管理类子命令需要管理员权限（op）。完整清单见 [docs/10-使用指南.md](docs/10-使用指南.md)。

| 分类 | 示例 |
| --- | --- |
| 阵营与关系 | `/rp faction relation <a> <b> set <hostile\|neutral\|friendly>`、`/rp faction group relation <g1> <g2> <type>` |
| 职业 | `/rp profession list`、`/rp profession create <id> <factionId> <true或false> [显示名]` |
| 角色 | `/rp character list`、`/rp character cooldown`、`/rp character deploy <职业编号>`（空装） |
| 状态与经验 | `/rp state`、`/rp kill <玩家>`、`/rp xp add <玩家> <值> <标题>`、`/rp settle all` |
| 事件与阶段 | `/rp event trigger <id>`、`/rp phase set <id>`、`/rp gameover` |
| 动画与刷新 | `/rp animation play <id>`、`/rp spawn trigger <id>` |
| 数据服务 | `/rp data status`、`/rp data events [n]`、`/rp data flush` |

## 构建

本地构建已配置国内镜像：Gradle 发行版走腾讯云，Maven Central 走阿里云。

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export GRADLE_USER_HOME=/Users/bananaxiao/Documents/MirageV/mod/CCNR-Com/.gradle-home   # CCNR 系列共享缓存（.gradle-home 惯例不提交）
./scripts/fetch-corpse.sh   # 首次构建前取 Corpse 编译期依赖（libs/，已存在则跳过）
./gradlew build             # 语法(-Xlint:all) + 风格(spotlessCheck) 门禁
./gradlew test -PrunTests   # 单元测试（离线默认不跑；CI 强制）
./gradlew runServer / runClient
```

产物为 `build/libs/ccnr_rp-2.35.0.jar`。工程规范见 [docs/01](docs/01-工程规范.md)，开发注意见 [AGENTS.md](AGENTS.md)。

## 持续集成

[GitHub Actions](.github/workflows/build.yml)：`main` push / PR / `v*` 标签时执行 构建 + spotlessCheck + 单测并上传产物；打 `v*` 标签时自动把 jar 附加到对应 GitHub Release。

## 技术栈

- Forge 1.20.1（47.2.0+），Java 17 字节码 / JDK 21 构建，Mojang 官方映射
- 运行时零第三方强制依赖；**Corpse（henkelmax，modid=`corpse`）** 为可选联动
- 配置与存档：JSON（Gson），`config/ccnr_rp/`（管理配置）与 `world/ccnr_rp/`（运行时数据）
- 风格：spotless（palantirJavaFormat + license 头）；测试：JUnit5（`-PrunTests` 门控）；CI：GitHub Actions

## 目录

- `src/main/java/com/ccnrcom/rp/`——模组逻辑（按系统分包）
- `src/test/java/com/ccnrcom/rp/`——JUnit5 单元测试
- `config/ccnr_rp/`——管理配置（阵营/职业/事件/阶段/动画/刷新波，JSON）
- `world/ccnr_rp/`——运行时数据（角色/账本/皮肤）
- `docs/`——设计文档与任务分解

## License

MIT —— 见 [LICENSE](LICENSE)。
