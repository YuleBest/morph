package com.yule.morph.conversion

/** Bilibili AV <-> BV converter (new Base58 algorithm per docs; supports old AV/BV IDs too). */
object BilibiliAvBv {
    private const val TABLE = "FcwAPNKTMug3GV5Lj7EJnHpWsx4tb8haYeviqBz6rkCy12mUSDQX9RdoZf"
    private val S = intArrayOf(0, 1, 2, 9, 7, 5, 6, 4, 8, 3, 10, 11)
    private const val BASE = 58L
    private const val MAX_BIT = 1L shl 51
    private const val XOR = 23442827791579L
    private const val MASK = MAX_BIT - 1L
    const val MAX_AV = MASK

    private val bvRegex = Regex("(?i)BV1[0-9A-Za-z]{9}")
    private val avRegex = Regex("(?i)\\bav\\s*([0-9]{1,16})\\b")
    private val aidRegex = Regex("[?&]aid=([0-9]{1,16})")
    private val digitsRegex = Regex("^\\d{1,16}$")

    data class AvBvResult(
        val avNumber: Long,
        val bvCode: String,
        val avText: String = "av$avNumber"
    )

    fun avToBv(av: Long): String {
        require(av in 0L..MAX_AV) { "AV 号超出支持范围（0 ~ $MAX_AV）" }
        val r = "BV1         ".toCharArray()
        var it = 11
        var tmp = (av or MAX_BIT) xor XOR
        while (tmp != 0L) {
            if (it < 3) throw IllegalArgumentException("AV 号编码位数超出预期")
            r[S[it]] = TABLE[(tmp % BASE).toInt()]
            tmp /= BASE
            it--
        }
        return String(r)
    }

    fun bvToAv(bvInput: String): Long {
        val t = bvInput.trim()
        val normalized = when {
            t.length == 12 && t.startsWith("bv", ignoreCase = true) -> "BV" + t.substring(2)
            else -> t
        }
        require(normalized.length == 12 && normalized.startsWith("BV1")) {
            "BV 号格式不正确（应为 12 位、BV1 开头，例如 BV17x411w7KC）"
        }
        var r = 0L
        for (i in 3 until 12) {
            val ch = normalized[S[i]]
            val idx = TABLE.indexOf(ch)
            require(idx >= 0) { "BV 号包含非法字符「$ch」（字符表不含 0、I、O、l）" }
            r = r * BASE + idx
        }
        return (r and MASK) xor XOR
    }

    /** Accepts "av170001", "AV170001", "170001", "BV17x411w7KC", or pasted bilibili URL/share text. */
    fun convertAny(raw: String): AvBvResult {
        val s = raw.trim()
        require(s.isNotEmpty()) { "请输入 AV 号或 BV 号" }

        bvRegex.find(s)?.value?.let { matched ->
            val foundBv = "BV" + matched.substring(2)
            val av = bvToAv(foundBv)
            return AvBvResult(av, foundBv)
        }

        val avMatch = avRegex.find(s)?.groupValues?.get(1)
            ?: aidRegex.find(s)?.groupValues?.get(1)
            ?: if (digitsRegex.matches(s)) s else null
        if (avMatch != null) {
            val av = avMatch.toLongOrNull() ?: throw IllegalArgumentException("AV 号数值过大，超出 Long 可解析范围")
            return AvBvResult(av, avToBv(av))
        }
        // Direct 12-char BV string (already handled by bvRegex above) or friendly failure.
        throw IllegalArgumentException("未识别出有效编号：请输入 AV 号（如 av170001 / 170001）或 12 位 BV 号（如 BV17x411w7KC），也可直接粘贴 B站视频链接")
    }
}
