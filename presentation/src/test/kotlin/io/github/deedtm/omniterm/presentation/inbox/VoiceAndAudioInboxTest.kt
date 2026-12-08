package io.github.deedtm.omniterm.presentation.inbox

import io.github.deedtm.omniterm.domain.model.InboxAttachment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VoiceAndAudioInboxTest {

    @Test
    fun `builds valid 44-byte RIFF WAVE PCM header`() {
        val pcmBytes = 32_000
        val header = WavHeaderUtil.buildHeader(pcmBytes, sampleRateHz = 16_000, channels = 1, bitsPerSample = 16)

        assertEquals(44, header.size)
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(header, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(header, 36, 4, Charsets.US_ASCII))

        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + pcmBytes, buf.getInt(4))
        assertEquals(1.toShort(), buf.getShort(20))
        assertEquals(1.toShort(), buf.getShort(22))
        assertEquals(16_000, buf.getInt(24))
        assertEquals(32_000, buf.getInt(28))
        assertEquals(pcmBytes, buf.getInt(40))
    }

    @Test
    fun `detects audio and image attachments accurately`() {
        val wav = InboxAttachment("file:///tmp/v.wav", "voice.wav", "audio/wav")
        val ogg = InboxAttachment("content://tg/1", "audio_1.ogg", "application/octet-stream")
        val jpg = InboxAttachment("content://media/2", "sched.jpg", "image/jpeg")
        val pdf = InboxAttachment("content://doc/3", "rules.pdf", "application/pdf")

        assertTrue(wav.isAudio)
        assertFalse(wav.isImage)
        assertTrue(ogg.isAudio)
        assertTrue(jpg.isImage)
        assertFalse(jpg.isAudio)
        assertFalse(pdf.isAudio)
        assertFalse(pdf.isImage)
    }
}
