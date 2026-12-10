# 租约入口名册 · 旁附 WHY（1277）

名册本体在 `tools/lease-entry-roster.json`。本文件是它的**旁附理由**：
往名册加/删任何文件名，必须在本表同步写一行理由（批次号 + 为什么非它不可）。
`LeaseEntryGuardTest.名册每条都有理由_没写理由就红` 逐条核：
名册里每个文件在本表都要有一条非空理由；**只加文件名不写理由 ⇒ 红**；
本表有名册没有的残留行也红（不许留过期理由冒充登记）。

提交信息另可带 `roster:` 前缀说明（二选一，本仓以旁附 WHY 为准）。

| 文件（相对 src/main/java，斜杠归一） | 理由（批次 · 为什么它必须碰租约） |
| --- | --- |
| com/example/zhengdao/baopu/authz/LeaseRules.kt | 467：租约法条/范围判定本体，marker 词族源头；判定层不许复制第二份。 |
| com/example/zhengdao/baopu/authz/LeaseStore.kt | 467：租约 grant/hit/revoke 存储本体；R2-5 撤销立即失效的落点。 |
| com/example/zhengdao/baopu/authz/LeaseLedger.kt | 467：租约使用留痕（rememberRoot），账与授权同源。 |
| com/example/zhengdao/baopu/authz/LeaseAdvice.kt | 467：建议层只读租约读数；不许持 Store、不许调 grant。 |
| com/example/zhengdao/baopu/authz/LeaseGate.kt | 467：租约闸本体；每次用租约都过这里。 |
| com/example/zhengdao/baopu/authz/LeaseReadings.kt | 558：租约读数唯一取数口（liveCount＋账本 replay）；不在 marker 词族里，必须显式登记。 |
| com/example/zhengdao/baopu/agent/GuardPipeline.kt | 467：流水线过租约闸的接线点。 |
| com/example/zhengdao/baopu/agent/ConfirmFlow.kt | 467：人在环批准时授租约，resumeWithApproval 是唯一 grant 点。 |
| com/example/zhengdao/baopu/agent/RunEngine.kt | 467：执行前过租约闸；撤销/过期后不许续跑。 |
| com/example/zhengdao/baopu/agent/AskGovernance.kt | 499：硬线布尔式抽成 AskHardLines 供租约借用，不复制第二份判定。 |
| com/example/zhengdao/baopu/agent/tools/GovernanceStateTool.kt | 558：出口 lease 段只读 LeaseReadings；marker 认不出该词族，必须显式登记。 |
| com/example/zhengdao/ui/baopu/BaopuConfirmCard.kt | 467：确认卡显示租约文案（中英各一条，缺一即红）。 |
| com/example/zhengdao/baopu/mcp/server/McpCallLease.kt | 584：MCP tools/call 每次过 LeaseStore.hit/LeaseRules.classOf；只加调用点，判定零改动。 |
| com/example/zhengdao/baopu/peer/PeerOutboundGate.kt | 548：外发即租约，peer/probe 走 grant/hit/noteUsed；判定层零改动。 |
| com/example/zhengdao/baopu/peer/McpPeerProbeWiring.kt | 707：探针生产接线（G-705-2），grant→probe→settle 装配；无第二条授租约路。 |
| com/example/zhengdao/baopu/authz/LiveGrantRevoke.kt | 1081：撤销授权/租约的唯一调用点，只收不授；显式申报扩面。 |
| com/example/zhengdao/ui/baopu/BaopuChatController.kt | 1081：记录页「生效中的授权」行来源（只读 active）＋转发钮；不 grant、不 hit、不判范围。 |

## 变更登记（新增/删除时在此追加一行）

（初始登记：1277 把原测试内联名册原样迁出，17 条一一对应，零增删。）
