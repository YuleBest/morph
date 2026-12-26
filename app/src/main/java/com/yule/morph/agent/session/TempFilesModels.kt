package com.yule.morph.agent.session

data class TempFileItemView(
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    val cleanable: Boolean,
    val protectedFile: Boolean,
    val physicalDelete: Boolean,
    val tagLabel: String
)

data class TempFilesOverview(
    val totalBytes: Long,
    val totalCount: Int,
    val cleanableBytes: Long,
    val cleanableCount: Int,
    val protectedCount: Int,
    val protectedBytes: Long,
    val physicalCleanableBytes: Long,
    val items: List<TempFileItemView>
)

data class TempCleanupResult(
    val removedSessionRefs: Int,
    val deletedPhysicalFiles: Int,
    val freedBytes: Long
)
