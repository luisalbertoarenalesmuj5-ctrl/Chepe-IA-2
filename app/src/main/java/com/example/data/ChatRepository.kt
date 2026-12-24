package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.ai.ChepeSpecialty
import com.example.data.local.ChepeDao
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_IMAGE_DIMENSION_PX = 1280
private const val JPEG_QUALITY = 85

class ChatRepository(
    private val context: Context,
    private val dao: ChepeDao
) {
    val conversations: Flow<List<ConversationEntity>> = dao.observeConversations()

    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
        dao.observeMessages(conversationId)

    suspend fun getConversation(conversationId: Long): ConversationEntity? =
        dao.getConversationById(conversationId)

    suspend fun getMessages(conversationId: Long): List<MessageEntity> =
        dao.getMessagesForConversation(conversationId)

    suspend fun createConversation(
        firstPrompt: String,
        specialty: ChepeSpecialty,
        hasImage: Boolean
    ): Long {
        val now = System.currentTimeMillis()
        val title = buildConversationTitle(firstPrompt, hasImage)
        return dao.insertConversation(
            ConversationEntity(
                title = title,
                specialtyId = specialty.id,
                lastMessagePreview = firstPrompt.ifBlank { "Análisis de imagen" }.take(90),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateConversationAfterReply(
        conversationId: Long,
        specialty: ChepeSpecialty,
        previewText: String
    ) {
        val existing = dao.getConversationById(conversationId) ?: return
        dao.updateConversationMetadata(
            conversationId = conversationId,
            title = existing.title,
            specialtyId = specialty.id,
            preview = previewText.replace('\n', ' ').trim().take(90),
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun updateConversationSpecialty(conversationId: Long, specialty: ChepeSpecialty) {
        dao.updateConversationSpecialty(conversationId, specialty.id)
    }

    suspend fun saveMessage(
        conversationId: Long,
        role: String,
        text: String,
        imagePath: String? = null,
        isError: Boolean = false
    ): Long {
        return dao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = role,
                text = text,
                imagePath = imagePath,
                isError = isError,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteMessage(messageId: Long) {
        dao.deleteMessageById(messageId)
    }

    suspend fun deleteConversation(conversationId: Long) {
        val messages = dao.getMessagesForConversation(conversationId)
        withContext(Dispatchers.IO) {
            messages.mapNotNull { it.imagePath }.forEach { path ->
                runCatching { File(path).delete() }
            }
        }
        dao.deleteConversation(conversationId)
    }

    suspend fun clearAllConversations() {
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "attachments")
            if (dir.exists()) {
                dir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        }
        dao.deleteAllConversations()
    }

    suspend fun persistCompressedImage(uri: Uri): String = withContext(Dispatchers.IO) {
        val rawBitmap = decodeBitmapFromUri(uri)
        val scaledBitmap = scaleBitmapDown(rawBitmap, MAX_IMAGE_DIMENSION_PX)
        if (scaledBitmap !== rawBitmap) {
            rawBitmap.recycle()
        }

        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val file = File(dir, "img_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out ->
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        }
        scaledBitmap.recycle()
        file.absolutePath
    }

    suspend fun loadBitmapFromPath(path: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            BitmapFactory.decodeFile(path)
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun decodeBitmapFromUri(uri: Uri): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = false
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    }

    private fun scaleBitmapDown(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val largest = max(width, height)
        if (largest <= maxDimension) return bitmap

        val ratio = maxDimension.toFloat() / largest.toFloat()
        val targetWidth = (width * ratio).roundToInt().coerceAtLeast(1)
        val targetHeight = (height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }

    private fun buildConversationTitle(prompt: String, hasImage: Boolean): String {
        val cleaned = prompt.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isBlank()) {
            return if (hasImage) "Análisis de imagen" else "Nueva conversación"
        }
        return if (cleaned.length <= 42) cleaned else cleaned.take(39).trimEnd() + "…"
    }
}
