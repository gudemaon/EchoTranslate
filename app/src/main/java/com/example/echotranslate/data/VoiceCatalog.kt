package com.example.echotranslate.data

/**
 * 音色目录（Phase 06-FIX）：服务商（+ 模型）→ 系统音色 Voice ID 的映射。
 *
 * 设置页的音色区默认只给「女声 / 男声」两个选项，选中后映射到
 * 各服务商官方系统音色的具体 Voice ID；其余音色（克隆/自定义）
 * 由用户在「高级设置」中直接填写。
 *
 * 注意：音色可用性依赖账号权限（如 MiniMax 平台部分音色需单独激活），
 * 映射的 ID 若被服务端拒绝，可在高级设置中改用自定义音色。
 * 同一服务商的各模型目前共用同一套系统音色，[modelId] 预留作按模型
 * 细分映射的入口（当前无需分支）。
 */
object VoiceCatalog {

    /** 默认女声 Voice ID；null = 该服务商无内置映射（界面走自定义音色路径）。 */
    fun femaleVoice(preset: ServicePreset, modelId: String = ""): String? = when (preset) {
        // MiniMax 系统音色：female-shaonv（少女声，speech-2.8-turbo 真机验证可用）
        ServicePreset.MINIMAX -> "female-shaonv"
        // OpenAI TTS：nova（女声）
        ServicePreset.OPENAI -> "nova"
        else -> null
    }

    /** 默认男声 Voice ID；null = 该服务商无内置映射（界面走自定义音色路径）。 */
    fun maleVoice(preset: ServicePreset, modelId: String = ""): String? = when (preset) {
        // MiniMax 系统音色：male-qn-qingse（青年男声）
        ServicePreset.MINIMAX -> "male-qn-qingse"
        // OpenAI TTS：onyx（男声）
        ServicePreset.OPENAI -> "onyx"
        else -> null
    }

    /** 该服务商的内置音色 ID 列表（高级设置提示用）。 */
    fun builtInVoices(preset: ServicePreset): List<String> = listOfNotNull(
        femaleVoice(preset),
        maleVoice(preset)
    )
}