package tv.own.owntv.soso.app

import org.junit.Assert.assertEquals
import org.junit.Test

class FreezesTest {
    @Test
    fun `the cause is the last thing done and who asked for it`() {
        val stack = listOf("java.lang.Object.wait", "java.util.Foo.bar", "androidx.media3.exoplayer.ExoPlayerImpl.setVideoSurface", "android.os.Looper.loop", "tv.own.owntv.player.LivePreviewEngine.attach")
        assertEquals(listOf("Object.wait", "ExoPlayerImpl.setVideoSurface", "LivePreviewEngine.attach"), causeOf(stack))
    }
}
