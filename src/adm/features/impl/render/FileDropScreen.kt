package com.adm.features.impl.render

import com.adm.AdmMod.mc
import com.adm.features.ModuleManager
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import java.awt.EventQueue
import java.awt.FileDialog
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.math.max
import kotlin.math.min

/**
 * A small purple menu that saves a file dragged in from the OS.
 *
 * Minecraft forwards SDL drop events to [Screen.onFilesDrop], so the file is copied straight into
 * [folder] and then handed to [onPick] as a bare file name. Files already in the folder are listed
 * and can be clicked instead. "Browse..." opens the normal OS file picker as a fallback.
 */
class FileDropScreen(
    private val titleText: String,
    private val folder: Path,
    extensions: List<String>,
    initial: String?,
    private val hint: String,
    private val previous: Screen?,
    private val onPick: (String) -> Unit,
    private val validate: ((Path) -> String?)? = null,
) : Screen(Component.literal(titleText)) {

    private val exts = extensions.map { if (it.startsWith(".")) it.lowercase() else ".${it.lowercase()}" }

    private var selected = initial?.trim().orEmpty()
    private var status = ""
    private var statusColor = NEUTRAL
    private var files: List<String> = emptyList()
    private var scroll = 0

    private val winW get() = min(460, width - 20)
    private val winH get() = min(340, height - 20)
    private val winX get() = (width - winW) / 2
    private val winY get() = (height - winH) / 2

    private val dropX get() = winX + 12
    private val dropY get() = winY + 34
    private val dropW get() = winW - 24
    private val dropH = 84

    private val listX get() = winX + 12
    private val listTop get() = dropY + dropH + 30
    private val listW get() = winW - 24
    private val listBottom get() = winY + winH - 42
    private val listH get() = listBottom - listTop

    private val browseX get() = winX + 12
    private val doneX get() = winX + winW - 92
    private val buttonY get() = winY + winH - 30

    init {
        refresh()
    }

    private fun refresh() {
        files = runCatching {
            Files.createDirectories(folder)
            Files.list(folder).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) && matches(it.fileName.toString()) }
                    .map { it.fileName.toString() }
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList()
            }
        }.getOrElse { emptyList() }
    }

    private fun matches(name: String): Boolean =
        exts.any { name.lowercase().endsWith(it) }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        val x = winX
        val y = winY
        val w = winW
        val h = winH

        graphics.fill(x, y, x + w, y + h, BACKGROUND)
        graphics.fill(x, y, x + w, y + 2, ACCENT)
        graphics.text(font, "§l$titleText", x + 12, y + 9, WHITE, false)

        // Drop target.
        val dx = dropX
        val dy = dropY
        graphics.fill(dx, dy, dx + dropW, dy + dropH, 0x14FFFFFF)
        border(graphics, dx, dy, dx + dropW, dy + dropH, ACCENT)
        graphics.centeredText(font, "Drag & drop a file here", dx + dropW / 2, dy + 24, WHITE)
        graphics.centeredText(font, hint, dx + dropW / 2, dy + 40, GRAY)
        val accepted = exts.joinToString(" / ")
        graphics.centeredText(font, accepted, dx + dropW / 2, dy + 56, GRAY)
        val chosen = if (selected.isEmpty()) "Nothing selected yet" else "Selected: $selected"
        graphics.centeredText(font, chosen, dx + dropW / 2, dy + 70, if (selected.isEmpty()) GRAY else SUCCESS)

        // Status line.
        if (status.isNotEmpty()) graphics.text(font, status, x + 12, dy + dropH + 9, statusColor, false)

        // Files already in the folder.
        graphics.text(font, "Files in folder", listX, listTop - 11, GRAY, false)
        graphics.fill(listX, listTop, listX + listW, listBottom, 0x0FFFFFFF)
        scroll = scroll.coerceIn(0, max(0, files.size * ROW_H - listH))
        graphics.enableScissor(listX, listTop, listX + listW, listBottom)
        val first = max(0, scroll / ROW_H)
        val last = min(files.size, first + listH / ROW_H + 2)
        for (i in first until last) {
            val name = files[i]
            val rowY = listTop - scroll + i * ROW_H
            val hovered = mouseX in listX..listX + listW && mouseY in rowY until rowY + ROW_H
            when {
                name == selected -> graphics.fill(listX, rowY, listX + listW, rowY + ROW_H, 0x502D7EFF)
                hovered -> graphics.fill(listX, rowY, listX + listW, rowY + ROW_H, 0x18FFFFFF)
            }
            graphics.text(font, name, listX + 6, rowY + 6, if (name == selected) WHITE else 0xFFCCCCCC.toInt(), false)
            if (name == selected) graphics.text(font, "selected", listX + listW - 6 - font.width("selected"), rowY + 6, SUCCESS, false)
        }
        graphics.disableScissor()

        if (files.isEmpty()) {
            graphics.centeredText(font, "No ${exts.first()} files yet", listX + listW / 2, listTop + listH / 2 - 4, GRAY)
        } else if (files.size * ROW_H > listH) {
            val total = files.size * ROW_H
            val barX = listX + listW - 5
            val thumbH = max(20, listH * listH / total)
            val thumbY = listTop + (listH - thumbH) * scroll / (total - listH)
            graphics.fill(barX, listTop, barX + 3, listBottom, 0x20FFFFFF)
            graphics.fill(barX, thumbY, barX + 3, thumbY + thumbH, ACCENT)
        }

        drawButton(graphics, browseX, buttonY, 84, 20, "Browse...", mouseX, mouseY)
        drawButton(graphics, doneX, buttonY, 80, 20, "Done", mouseX, mouseY)

        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
    }

    private fun drawButton(graphics: GuiGraphicsExtractor, bx: Int, by: Int, bw: Int, bh: Int, label: String, mouseX: Int, mouseY: Int) {
        val hovered = mouseX in bx..bx + bw && mouseY in by..by + bh
        graphics.fill(bx, by, bx + bw, by + bh, if (hovered) 0x40B07CFF else 0x20FFFFFF)
        border(graphics, bx, by, bx + bw, by + bh, if (hovered) ACCENT else 0x40FFFFFF)
        graphics.centeredText(font, label, bx + bw / 2, by + (bh - 8) / 2, WHITE)
    }

    private fun border(graphics: GuiGraphicsExtractor, x1: Int, y1: Int, x2: Int, y2: Int, color: Int) {
        graphics.fill(x1, y1, x2, y1 + 1, color)
        graphics.fill(x1, y2 - 1, x2, y2, color)
        graphics.fill(x1, y1, x1 + 1, y2, color)
        graphics.fill(x2 - 1, y1, x2, y2, color)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick)
        val mx = event.x().toInt()
        val my = event.y().toInt()

        if (mx in browseX..browseX + 84 && my in buttonY..buttonY + 20) {
            browse()
            return true
        }
        if (mx in doneX..doneX + 80 && my in buttonY..buttonY + 20) {
            onClose()
            return true
        }
        if (mx in listX..listX + listW && my in listTop until listBottom) {
            val index = (my - listTop + scroll) / ROW_H
            val rowY = listTop - scroll + index * ROW_H
            val name = files.getOrNull(index)
            if (name != null && my in rowY until rowY + ROW_H) {
                select(name, "Selected $name")
                return true
            }
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double): Boolean {
        scroll = (scroll - (vertical * ROW_H * 2).toInt()).coerceIn(0, max(0, files.size * ROW_H - listH))
        return true
    }

    override fun onFilesDrop(paths: List<Path>) {
        val valid = paths.firstOrNull { it.fileName != null && matches(it.fileName.toString()) }
        if (valid == null) {
            fail("Drop a ${exts.joinToString(" or ")} file.")
            return
        }
        accept(valid)
    }

    private fun accept(path: Path) {
        val name = path.fileName?.toString() ?: return
        if (!runCatching { Files.isRegularFile(path) }.getOrDefault(false)) {
            fail("That is not a file.")
            return
        }
        if (!matches(name)) {
            fail("Only ${exts.joinToString(" or ")} files are accepted.")
            return
        }
        val target = runCatching {
            Files.createDirectories(folder)
            val destination = folder.resolve(name)
            val same = runCatching { Files.isSameFile(path, destination) }.getOrDefault(false)
            if (!same) Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING)
            destination
        }.getOrElse {
            fail("Could not save: ${it.message ?: it.javaClass.simpleName}")
            return
        }
        val problem = validate?.invoke(target)
        if (problem != null) {
            fail(problem)
            return
        }
        refresh()
        select(name, "Saved $name")
    }

    private fun select(name: String, message: String) {
        selected = name
        status = message
        statusColor = SUCCESS
        onPick(name)
        ModuleManager.saveConfigurations()
    }

    private fun fail(message: String) {
        status = message
        statusColor = ERROR
    }

    private fun browse() {
        EventQueue.invokeLater {
            runCatching {
                val dialog = FileDialog(null as java.awt.Frame?, "Choose ${titleText.lowercase()}", FileDialog.LOAD)
                dialog.setFilenameFilter { _, name -> matches(name) }
                dialog.isVisible = true
                val directory = dialog.directory
                val file = dialog.file
                if (file != null) {
                    val chosen = if (directory != null) Path.of(directory, file) else Path.of(file)
                    mc.execute { accept(chosen) }
                }
            }.onFailure {
                mc.execute { fail("Could not open the file picker: ${it.message ?: it.javaClass.simpleName}") }
            }
        }
    }

    override fun onClose() {
        ModuleManager.saveConfigurations()
        if (previous != null) mc.gui.setScreen(previous) else super.onClose()
    }

    override fun isPauseScreen(): Boolean = false

    private companion object {
        const val ROW_H = 20
        val BACKGROUND = 0xF00B1A33.toInt()
        val ACCENT = 0xFF2D7EFF.toInt()
        val WHITE = 0xFFFFFFFF.toInt()
        val GRAY = 0xFF9E9E9E.toInt()
        val NEUTRAL = 0xFFB0B0B0.toInt()
        val SUCCESS = 0xFF6FCF97.toInt()
        val ERROR = 0xFFFF6B6B.toInt()
    }
}
