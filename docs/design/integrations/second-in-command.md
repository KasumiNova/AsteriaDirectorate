# SecondInCommand（舰队副官）联动技术规范

> 对象版本：SecondInCommand 1.8.0（gameVersion 0.98a-RC5，作者 Lukas04）。
> 现行已实装天赋与技能数值设计见 `docs/design/skills/10-sic-skills.md`（天赋 `astd_sc_wanxing`「菀星智能」）。

## 0. 调研来源与接入方式

- 本机已装模组：`/mnt/store/Games/Starsector098-linux/mods/SecondInCommand/`，附带完整 `src/` 源码与全部数据文件。
- `dev-resources/sources/second_in_command/`：同一模组的反编译 Java 副本，用于核对 Kotlin 源码未覆盖的类（如 `SCBaseAptitudePlugin`、`SCOfficer`、`SCAptitudeSection`）。

SiC 通过 `getMergedSpreadsheetDataForMod` 合并所有启用模组在同路径下的 CSV，以数据驱动方式注册天赋和技能。ASTD 只需在自己模组目录放置对应 CSV 行并提供插件类即可接入，不需要注册代码。SiC 缺失时不会读取这些 CSV，因此可作为软依赖。

## 1. SecondInCommand 接入点清单

### 1.1 天赋/技能注册机制（数据驱动，零注册代码）

- `SCModPlugin.onApplicationLoad` 依次调用 `SCSpecStore.loadCategoriesFromCSV()` / `loadAptitudeSpecsFromCSV()` / `loadSkillSpecsFromCSV()`，三者均用 `Global.getSettings().getMergedSpreadsheetDataForMod("id", "data/config/secondInCommand/<文件>", "second_in_command")` 加载，merged 语义意味着**任何启用模组在同一路径放置的同名 CSV 行都会被合并进来**。
- 插件类加载：`SCAptitudeSpec.getPlugin()` 用 `Global.getSettings().scriptClassLoader.loadClass(pluginPath).newInstance()`，scriptClassLoader 覆盖所有模组 jar，ASTD jar 内的 Kotlin 类可直接被加载，类路径写全限定名即可。
- **关键陷阱**：SiC 从 CSV 的 `fs_rowSource` 列用 `filterModPath` 反推 mods 下的**文件夹名**，再 `enabledModsCopy.find { it.dirName == modName }!!`（非空断言）。ASTD 安装文件夹名必须与 ModSpec 的 dirName 一致（当前为 `mods/ASTD`）；玩家若重命名文件夹，SiC 加载 ASTD 的行时会直接 NPE 崩溃。

### 1.2 数据文件格式

| 文件 | 列 | 说明 |
|---|---|---|
| `data/config/secondInCommand/SCAptitudes.csv` | id,name,categories,spawnWeight,color,tags,order,plugin | 天赋定义。tags 支持 `startingOption`、`always_show_in_codex`、`hide_in_codex`、`restricted` |
| `data/config/secondInCommand/SCSkills.csv` | id,name,iconPath,npcSpawnWeight,plugin | 技能定义。iconPath 经 `Global.getSettings().loadTextureCached` 加载，可用 ASTD 自有 `graphics/` 路径；npcSpawnWeight 留空=NPC 永不选 |
| `data/config/secondInCommand/SCCategories.csv` | id,name,color | 天赋类别，仅用于互斥（同类别天赋在同一舰队/雇佣池互斥） |

另需 `data/world/factions/default_ranks.json` 添加一条 `executive_officer_<天赋id>` 职位条目（JSON 跨模组按键合并）。

### 1.3 API hook 点

天赋插件基类 `second_in_command.specs.SCBaseAptitudePlugin`：

- `getOriginSkillId()`：基石技能 id（自动解锁的根技能）。
- `createSections()`：用 `SCAptitudeSection(canChooseMultiple, requiredPreviousSkills, soundId)` 组织技能树段，`addSkill(skillId)` 逐个挂技能。
- `getNPCFleetSpawnWeight(data, fleet)`：抽象方法必须实现，决定 NPC 舰队 roll 到该天赋的权重。
- `getMarketSpawnweight(market)`：市场通讯目录雇佣池权重。
- `getCryopodSpawnWeight(system)`：休眠舱/残骸打捞投放权重。
- `guaranteePick(fleet)`：控制 NPC 舰队是否必选该天赋的钩子，默认 false。
- `addCodexDescription(tooltip)`：Codex 条目文案。

技能插件基类 `second_in_command.specs.SCBaseSkillPlugin`：

- `applyEffectsBeforeShipCreation(data, stats, variant, hullSize, id)`：主力钩子，按 `variant` 判定舰船后往 `MutableShipStatsAPI` 挂 modifier。
- `applyEffectsAfterShipCreation` / `applyEffectsToFighterSpawnedByShip`：实体级与战机级钩子。
- `advance(data, amount)` / `advanceInCombat(data, ship, amount)`：每帧钩子。
- `onActivation(data)` / `onDeactivation(data)`：技能启停钩子。
- `getAffectsString()` / `addTooltip(data, tooltip)`：UI 文案。
- `getNPCSpawnWeight(fleet)`：NPC roll 单个技能的权重。

程序化发放副官：
`SCUtils.createRandomSCOfficer(aptitudeId[, faction, random])` 造官，`SCUtils.getPlayerData().addOfficerToFleet(officer)` 入队；`SCUtils.changeOfficerAptitude(fleet, officer, aptitudeId)` 可改天赋。

### 1.4 模组共存/缺失检测

- SiC 模组 id：`second_in_command`。
- **数据+插件路径免检测**：SiC 未启用时 ASTD 的 SC CSV 不会被读取、插件类不会被加载，无需门控。
- **仅直调 SiC API 的代码需要门控**：全部 SiC 类引用集中在 `SicIntegration` 软依赖隔离入口，先过 `isEnabled()` 缓存判定。
- ASTD 的 `mod_info.json` **不得**把 `second_in_command` 写进 `dependencies`（保持软依赖）。

## 2. 维护注意事项

- **API 无官方承诺**：以上接口反推自 1.8.0 源码；SiC 升级后需回归验证 CSV 列与基类签名。
- **文件夹名敏感**：`SCSpecStore.filterModPath` 要求玩家保持 `mods/ASTD` 安装目录名不变。
- **卸载 SiC 的存档**：`SCOfficer`/`SCData` 随存档序列化，中途卸载 SiC 会损坏存档。
