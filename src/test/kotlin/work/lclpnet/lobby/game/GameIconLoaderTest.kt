package work.lclpnet.lobby.game

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import net.minecraft.world.item.ItemStack
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import work.lclpnet.game.api.GameConfig
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import javax.imageio.ImageIO

class GameIconLoaderTest {

    private val loader = GameIconLoader(LoggerFactory.getLogger("test"))

    @Test
    fun load_noIcon_null() = runTest {
        assertNull(loader.load(config { null }))
    }

    @Test
    fun load_unsupportedFormat_null() = runTest {
        assertNull(loader.load(config { ByteArrayInputStream(byteArrayOf(1, 2, 3)) }))
    }

    @Test
    fun load_openFails_null() = runTest {
        assertNull(loader.load(config { throw IOException("expected") }))
    }

    @Test
    fun load_validImage_64x64Png() = runTest {
        for ([width, height] in listOf(600 to 600, 64 to 64, 16 to 16, 300 to 100, 1 to 200)) {
            val bytes = png(BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB))
            val icon = loader.load(config { ByteArrayInputStream(bytes) })

            assertNotNull(icon)

            val result = withContext(Dispatchers.IO) {
                ImageIO.read(ByteArrayInputStream(icon!!.iconBytes()))
            }

            assertEquals(64, result.width)
            assertEquals(64, result.height)
        }
    }

    @Test
    fun toServerIcon_wideImage_croppedToCenter() {
        val image = BufferedImage(300, 100, BufferedImage.TYPE_INT_ARGB)

        for (y in 0 until 100) for (x in 0 until 300) {
            image.setRGB(x, y, if (x in 100 until 200) Color.GREEN.rgb else Color.RED.rgb)
        }

        val icon = GameIconLoader.toServerIcon(image)

        for (y in 0 until 64) for (x in 0 until 64) {
            assertEquals(Color.GREEN.rgb, icon.getRGB(x, y))
        }
    }

    private fun png(image: BufferedImage): ByteArray =
        ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()

    private fun config(open: () -> InputStream?) = object : GameConfig {
        override fun identifier() = "test"
        override fun icon(): ItemStack = throw UnsupportedOperationException()
        override fun openIconImage() = open()
    }
}
