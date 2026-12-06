package com.adm.features.impl.render

import com.adm.clickgui.settings.impl.ActionSetting
import com.adm.clickgui.settings.impl.BooleanSetting
import com.adm.clickgui.settings.impl.StringSetting
import com.adm.features.Category
import com.adm.features.Module
import com.mojang.blaze3d.platform.NativeImage
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.core.ClientAsset
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Avatar
import net.minecraft.world.entity.player.PlayerSkin
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Optional
import java.util.function.Supplier

/**
 * Puts a cape from a PNG in `config/engineerclient/capes/` on your player.
 *
 * Accepted sizes are the normal cape layouts: 64x32 (or 64x64 with the extra space ignored).
 * The file is read once and then re-used; press Reload after replacing it.
 */
object Capes : Module(
    name = "Capes",
    category = Category.RENDER,
    description = "Shows a cape loaded from a PNG file you put in engineerclient/capes.",
    key = null,
) {
    private val fileSetting = StringSetting(
        "Cape File",
        "",
        128,
        desc = "PNG file name inside config/engineerclient/capes, for example cape.png.",
        placeholder = "cape.png",
    )
    private val file by fileSetting

    private val choose by ActionSetting(
        "Choose Cape...",
        desc = "Opens a menu where you can drag a cape PNG in from your computer.",
    ) {
        mc.setScreenAndShow(
            FileDropScreen(
                titleText = "Cape",
                folder = capeDir(),
                extensions = listOf(".png"),
                initial = file,
                hint = "A 64x32 PNG works best",
                previous = mc.gui.screen(),
                onPick = { name ->
                    fileSetting.value = name
                    loadedName = null
                    texture = null
                },
                validate = ::validateCape,
            ),
        )
    }

    private val onlyMe by BooleanSetting(
        "Only My Cape",
        true,
        desc = "Apply the cape to your player only, instead of everyone you see.",
    )

    private val forceShow by BooleanSetting(
        "Always Show",
        true,
        desc = "Draw the cape even when your skin settings hide the cape.",
    )

    private val reload by ActionSetting(
        "Reload Cape",
        desc = "Read the PNG again after you replace it.",
    ) { loadedName = null }

    private const val NAMESPACE = "engineerclient"
    private val textureId: Identifier = Identifier.fromNamespaceAndPath(NAMESPACE, "capes/custom")

    /** Cape PNGs bundled with the mod, extracted into the capes folder on the first run. */
    private val builtInFiles = listOf("optifine-black", "optifine-red", "pickaxe", "sunset", "moon-sky", "pepsi-cape", "pepsi-blue", "pepsi-red")

    private fun installBundled() = runCatching {
        val dir = capeDir()
        Files.createDirectories(dir)
        for (name in builtInFiles) {
            val file = dir.resolve("$name.png")
            if (Files.exists(file)) continue
            val bundled = Capes::class.java.getResourceAsStream("/assets/$NAMESPACE/capes/$name.png") ?: continue
            bundled.use { Files.copy(it, file) }
        }
    }

    private var loadedName: String? = null
    private var texture: ClientAsset.ResourceTexture? = null

    /** Called at the end of AvatarRenderer.extractRenderState. */
    @JvmStatic
    fun applyCape(state: AvatarRenderState, entity: Avatar) {
        if (!enabled) return
        if (onlyMe && entity !== mc.player) return
        val name = file.trim()
        if (name.isEmpty()) return
        if (!ensureLoaded(name)) return
        val custom = texture ?: return
        state.skin = state.skin.with(
            PlayerSkin.Patch(
                Optional.empty(),
                Optional.of(custom),
                Optional.empty(),
                Optional.empty(),
            ),
        )
        if (forceShow) state.showCape = true
    }

    private fun ensureLoaded(name: String): Boolean {
        if (name == loadedName) return texture != null
        loadedName = name
        texture = null
        val dir = capeDir()
        runCatching { Files.createDirectories(dir) }
        val path = dir.resolve(if (name.endsWith(".png", ignoreCase = true)) name else "$name.png")
        return runCatching {
            Files.newInputStream(path).use { input ->
                val image = NativeImage.read(input)
                if (image.width != 64 || image.height < 32) {
                    image.close()
                    return@use
                }
                mc.textureManager.register(
                    textureId,
                    DynamicTexture(Supplier { "engineerclient custom cape" }, image),
                )
                texture = ClientAsset.ResourceTexture(textureId, textureId)
            }
            texture != null
        }.getOrElse { false }
    }

    private fun capeDir() = FabricLoader.getInstance().configDir.resolve(NAMESPACE).resolve("capes")

    private fun validateCape(path: Path): String? = runCatching {
        Files.newInputStream(path).use { input ->
            val image = NativeImage.read(input)
            try {
                if (image.width != 64 || image.height < 32) {
                    "Cape must be 64 wide and at least 32 tall (got ${image.width}x${image.height})."
                } else {
                    null
                }
            } finally {
                image.close()
            }
        }
    }.getOrElse { "That PNG could not be read: ${it.message ?: it.javaClass.simpleName}" }

    // Built-in capes, written into the capes folder on first run so there is nothing to download.
    private val builtIns = listOf(
        "pepsi-cape" to { image: NativeImage -> paint(image) { fill(0, 75, 147); disc(31, 15, 7, 227, 41, 52); disc(31, 15, 3, 255, 255, 255) } },
        "pepsi-blue" to { image: NativeImage -> paint(image) { fill(45, 126, 255); frame(2, 8, 16, 40) } },
        "pepsi-red" to { image: NativeImage -> paint(image) { fill(227, 41, 52); frame(2, 120, 10, 16) } },
    )

    init {
        installBundled()
        runCatching {
            val dir = capeDir()
            Files.createDirectories(dir)
            for ((name, paint) in builtIns) {
                val file = dir.resolve("$name.png")
                if (!Files.exists(file)) {
                    val image = NativeImage(64, 32, true)
                    try {
                        paint(image)
                        image.writeToFile(file)
                    } finally {
                        image.close()
                    }
                }
            }
        }
    }

    private fun paint(image: NativeImage, block: CapePainter.() -> Unit) =
        CapePainter(image).block()

    private class CapePainter(val image: NativeImage) {
        fun px(x: Int, y: Int, r: Int, g: Int, b: Int) {
            if (x < 0 || y < 0 || x >= image.width || y >= image.height) return
            image.setPixelABGR(x, y, (255 shl 24) or (b shl 16) or (g shl 8) or r)
        }

        fun fill(r: Int, g: Int, b: Int) {
            for (y in 0 until image.height) for (x in 0 until image.width) px(x, y, r, g, b)
        }

        fun disc(cx: Int, cy: Int, radius: Int, r: Int, g: Int, b: Int) {
            for (y in cy - radius..cy + radius) for (x in cx - radius..cx + radius) {
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= radius * radius) px(x, y, r, g, b)
            }
        }

        fun frame(inset: Int, r: Int, g: Int, b: Int) {
            for (i in 0 until inset) {
                for (x in 0 until image.width) {
                    px(x, i, r, g, b)
                    px(x, image.height - 1 - i, r, g, b)
                }
                for (y in 0 until image.height) {
                    px(i, y, r, g, b)
                    px(image.width - 1 - i, y, r, g, b)
                }
            }
        }
    }
}
