package com.yule.morph.job

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.yule.morph.conversion.PageRangeParser
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object PdfBoxTool {
    @Volatile private var initialized = false

    @Synchronized
    fun ensureInitialized(context: Context) {
        if (initialized) return
        PDFBoxResourceLoader.init(context.applicationContext)
        initialized = true
    }

    fun mergePdfs(context: Context, files: List<File>, outFile: File) {
        if (files.size < 2) throw IllegalArgumentException("合并 PDF 至少需要 2 个 PDF 文件")
        ensureInitialized(context)

        val target = PDDocument()
        val sources = mutableListOf<PDDocument>()
        try {
            for (file in files) {
                val src = loadReadablePdf(file)
                sources.add(src)
                for (i in 0 until src.numberOfPages) {
                    target.addPage(target.importPage(src.getPage(i)))
                }
            }
            if (target.numberOfPages == 0) throw IOException("合并结果没有页面")
            FileOutputStream(outFile).use { out -> target.save(out) }
        } finally {
            runCatching { target.close() }
            sources.forEach { runCatching { it.close() } }
        }
    }

    fun extractPages(context: Context, srcFile: File, pageSpec: String, outFile: File) {
        ensureInitialized(context)
        val src = loadReadablePdf(srcFile)
        try {
            val indices = PageRangeParser.parse(pageSpec, src.numberOfPages)
            val outDoc = PDDocument()
            try {
                for (idx in indices) {
                    outDoc.addPage(outDoc.importPage(src.getPage(idx)))
                }
                FileOutputStream(outFile).use { out -> outDoc.save(out) }
            } finally {
                runCatching { outDoc.close() }
            }
        } finally {
            runCatching { src.close() }
        }
    }

    private fun loadReadablePdf(file: File): PDDocument {
        val doc = try {
            PDDocument.load(file)
        } catch (t: Throwable) {
            throw IllegalArgumentException("PDF「${file.name}」无法读取（可能已加密或文件损坏）")
        }
        if (doc.isEncrypted) {
            runCatching { doc.close() }
            throw IllegalArgumentException("PDF「${file.name}」已加密，请解除密码后再操作")
        }
        if (doc.numberOfPages <= 0) {
            runCatching { doc.close() }
            throw IllegalArgumentException("PDF「${file.name}」没有可读取的页面")
        }
        return doc
    }
}
