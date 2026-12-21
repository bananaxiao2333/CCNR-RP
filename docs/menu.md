# 主菜单与本地存档

当前发行版本 `mod_version=2.35.0`，使用 Forge 1.20.1 和 Java 17。

## 安装

在客户端和服务端各安装 `ccnr_rp-2.35.0.jar`。菜单只在客户端加载。
同时安装独立 Menu 会重复接管标题画面，请只保留 RP 内置版本。
不包含 PM、Com、语音组件或外部数据库驱动。

## 自定义菜单

首次进入客户端时，模组会在 `config/ccnr_menu/` 生成 `menu.json` 和 `menu.example.json`。
菜单默认展示服务器列表、单人游戏、设置、退出游戏四个入口。
配置内 `enabled` 为 false 时使用原版主菜单。
背景支持轮播、单图、精灵图、GIF、纯色或原版全景。
素材使用配置目录内的相对路径。自备图片请另取文件名，避免与内置预设同名。
启动日志默认关闭，在 `bootLog.enabled` 中开启。

- `/ccnr_menu status` 查看配置和解析警告。
- `/ccnr_menu where` 查看路径。
- `/ccnr_menu reload` 重新读取菜单配置。
- `/ccnr_menu open` 在游戏里预览，按 Esc 返回。
- `/ccnr_menu reset` 备份现有配置后恢复默认菜单。

## 服务端文件

服务端的 `config/ccnr_rp/` 保存阵营、装备目录、玩家配装和权限。菜单配置独立保存在客户端。
每个世界的 `ccnr_rp/user_profiles.json` 按 UUID 保存角色、经验和待结算项目，`pending_notices.json` 保存离线通知。
`ccnr_rp/records/` 每次启动生成独立的 JSONL 流水文件。各服务器应使用独立的世界目录和配置目录。
原有文件存档直接沿用。数据库用户升级前，应先用原版本导出并核对玩家、配置及素材文件。升级后不再读取旧数据库和远程服务队列。
