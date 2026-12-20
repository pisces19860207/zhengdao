// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 离线训练好的冻结读出权重（由 ReservoirTrainer 在历史影子账本上训练）。
// 训练来源：880-shadow-1000.jsonl（1000 行 → 987 replay 行；按 session/时间切分 7:3：
//   legacy-S00..S06 训练 700 行，legacy-S07..S09 留出 287 行）。
// 读出：四头 × 17 个 Float（16 维特征 + 1 偏置），离线 150 epoch 归一化步长梯度下降；运行期只读。
// 留出读数（训练脚本原样）：下一惊异 acc=0.742 brier=0.177；异常 acc=0.606 brier=0.249；
//   门控建议 MAE=0.690；排序 acc=0.718（仅作影子参照，不宣称优于 64，见交付报告对照表）。
package com.example.zhengdao.baopu.reservoir

internal object ReservoirPretrained {

    const val SOURCE = "880-shadow-1000.jsonl; session/time split 7:3; frozen reservoir size 1024"

    const val TRAINED_ROWS = 700
    const val TRAIN_SESSIONS = 7
    const val TEST_NOTE = "held-out rows=287 sessions=legacy-S07..S09"

    val weights: ReservoirReadoutWeights = ReservoirReadoutWeights(
        rank = floatArrayOf(
            -4.6351f, 0.7036f, -2.6708f, 0.4663f, 2.8991f, -0.6299f, 4.1949f, 7.3267f,
            -5.0094f, 0.8832f, -0.2608f, 1.2638f, -5.1565f, -1.7912f, 0.8544f, 1.2439f,
            0.8592f,
        ),
        nextSurprise = floatArrayOf(
            16.1815f, -1.1848f, 1.9694f, 0.1321f, -19.6780f, 10.2575f, -21.9728f, -8.8776f,
            -1.3038f, 13.6639f, -12.5210f, -3.5953f, -8.6636f, 13.6618f, -3.8994f, -4.9159f,
            3.0903f,
        ),
        anomaly = floatArrayOf(
            -12.0901f, -6.4525f, -7.5066f, 1.9573f, 14.3426f, -9.5973f, 9.9988f, 20.5027f,
            -0.7434f, -4.3617f, 8.8772f, 0.7796f, 8.6974f, -4.3467f, -4.0564f, 4.6688f,
            -3.8662f,
        ),
        gate = floatArrayOf(
            -0.4829f, 0.7112f, -1.7717f, 0.0946f, 0.6476f, 1.8666f, 2.9234f, 7.5953f,
            -7.4973f, 3.5775f, -1.2402f, 1.5372f, -8.1922f, 0.1678f, 1.5940f, 1.7246f,
            0.4830f,
        ),
        trainedRows = TRAINED_ROWS,
        trainSessions = TRAIN_SESSIONS,
        testNote = TEST_NOTE,
    )
}