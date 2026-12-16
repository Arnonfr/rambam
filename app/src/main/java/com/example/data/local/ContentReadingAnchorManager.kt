package com.example.data.local

import android.content.Context
import org.json.JSONObject

data class ContentReadingAnchor(
    val contentId: String,
    val assignmentDate: String,
    val sectionId: String,
    val blockId: String,
    val blockIndex: Int,
    val textOffset: Int = 0,
    val pageNumber: Int? = null,
    val normalizedYOffset: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis()
)

/** Stores one independent, date-scoped anchor for every study/prayer content type. */
class ContentReadingAnchorManager(context: Context) {
    private val history = StudyHistoryStore.get(context)

    fun save(anchor: ContentReadingAnchor) =
        history.saveAnchor(anchor.contentId, anchor.assignmentDate, anchor.toJson().toString(), anchor.updatedAt)

    fun get(contentId: String, assignmentDate: String): ContentReadingAnchor? = history.anchor(contentId, assignmentDate).parse()

    fun getLatest(contentId: String): ContentReadingAnchor? = history.latestAnchor(contentId).parse()

    fun clear(contentId: String) = history.clearAnchors(contentId)

    fun clearAll() = history.clearAnchors()

    private fun String?.parse(): ContentReadingAnchor? = this?.let { raw -> runCatching { JSONObject(raw).toAnchor() }.getOrNull() }

    private fun ContentReadingAnchor.toJson() = JSONObject()
        .put("contentId", contentId)
        .put("assignmentDate", assignmentDate)
        .put("sectionId", sectionId)
        .put("blockId", blockId)
        .put("blockIndex", blockIndex)
        .put("textOffset", textOffset)
        .put("pageNumber", pageNumber)
        .put("normalizedYOffset", normalizedYOffset.toDouble())
        .put("updatedAt", updatedAt)

    private fun JSONObject.toAnchor() = ContentReadingAnchor(
        contentId = getString("contentId"),
        assignmentDate = getString("assignmentDate"),
        sectionId = getString("sectionId"),
        blockId = getString("blockId"),
        blockIndex = getInt("blockIndex"),
        textOffset = optInt("textOffset", 0),
        pageNumber = if (isNull("pageNumber")) null else getInt("pageNumber"),
        normalizedYOffset = optDouble("normalizedYOffset", 0.0).toFloat(),
        updatedAt = optLong("updatedAt", 0L)
    )
}
