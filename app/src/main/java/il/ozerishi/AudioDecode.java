package il.ozerishi;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/**
 * פענוח קובץ שמע (WAV, m4a/AAC, mp3, ogg - מה שהמכשיר יודע) ל-16kHz מונו, בחלקים של 0.1 שניה,
 * לתמלול הקלטות. בזרימה - בלי להחזיק את כל הקובץ בזיכרון (הקלטה של שעה = 115MB כ-16kHz).
 */
final class AudioDecode {
    private AudioDecode() {}

    static final int SR = 16000;

    interface Out {
        /** חלק של 16kHz מונו. זורק InterruptedException כשהתמלול בוטל. */
        void put(short[] pcm) throws InterruptedException;
    }

    /** אורך הקובץ במיקרו-שניות, או -1 אם לא ידוע (להצגת התקדמות). */
    static long durationUs(File f) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat fmt = ex.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/") && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                    return fmt.getLong(MediaFormat.KEY_DURATION);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            ex.release();
        }
        return -1;
    }

    /** מפענח את f ושולח אותו ל-out. זורק IOException בעברית אם אי אפשר. */
    @SuppressWarnings("deprecation")
    static void stream(File f, Out out) throws IOException, InterruptedException {
        // WAV של 16 ביט - ישירות (מהיר, ובמכשירים ישנים MediaExtractor לא תמיד קורא WAV)
        int[] sr = {0};
        short[] wav = null;
        if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".wav") && f.length() < 64L * 1024 * 1024) {
            try {
                wav = Wav.read16(f, sr);
            } catch (Throwable ignored) {
            }
        }
        if (wav != null) {
            Resampler rs = new Resampler(sr[0], out);
            rs.feed(wav, wav.length);
            rs.flush();
            return;
        }
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(f.getAbsolutePath());
            MediaFormat fmt = null;
            String mime = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat t = ex.getTrackFormat(i);
                String m = t.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    ex.selectTrack(i);
                    fmt = t;
                    mime = m;
                    break;
                }
            }
            if (fmt == null) throw new IOException("בקובץ אין שמע שאפשר לקרוא.");
            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(fmt, null, null, 0);
            codec.start();
            ByteBuffer[] ins = codec.getInputBuffers();
            ByteBuffer[] outs = codec.getOutputBuffers();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            Resampler rs = new Resampler(rate, out);
            boolean inDone = false, outDone = false;
            short[] mono = new short[0];
            while (!outDone) {
                if (Thread.interrupted()) throw new InterruptedException();
                if (!inDone) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer b = ins[ii];
                        ((java.nio.Buffer) b).clear(); // דרך Buffer: ב-4.4 אין ByteBuffer.clear() שמחזיר ByteBuffer
                        int n = ex.readSampleData(b, 0);
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi >= 0) {
                    if (info.size > 0) {
                        ByteBuffer b = outs[oi];
                        ((java.nio.Buffer) b).position(info.offset);
                        ((java.nio.Buffer) b).limit(info.offset + info.size);
                        ShortBuffer s = b.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                        int frames = s.remaining() / Math.max(1, channels);
                        if (mono.length < frames) mono = new short[frames];
                        for (int k = 0; k < frames; k++) {
                            int sum = 0;
                            for (int c = 0; c < channels; c++) sum += s.get(k * channels + c);
                            mono[k] = (short) (sum / Math.max(1, channels));
                        }
                        rs.feed(mono, frames);
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                } else if (oi == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) {
                    outs = codec.getOutputBuffers();
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        int r = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (r != rate) {
                            rate = r;
                            rs.flush();
                            rs = new Resampler(rate, out);
                        }
                    }
                }
            }
            rs.flush();
        } catch (IOException | InterruptedException e) {
            throw e;
        } catch (Throwable t) {
            Files.log("פענוח שמע: " + t);
            throw new IOException("לא הצלחתי לקרוא את קובץ השמע (" + f.getName() + ").");
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Throwable ignored) { }
                try { codec.release(); } catch (Throwable ignored) { }
            }
            ex.release();
        }
    }

    /** המרת קצב דגימה (אינטרפולציה לינארית) בזרימה, ופלט בחלקים של 1600 דגימות. */
    static final class Resampler {
        private final double step;
        private final Out out;
        private final short[] buf = new short[1600];
        private int n;
        private double t;      // מיקום הדגימה הבאה בפלט, ביחידות של דגימות קלט
        private long index;    // מספר דגימת הקלט הנוכחית
        private int prev;

        Resampler(int rate, Out out) {
            this.step = rate / (double) SR;
            this.out = out;
        }

        void feed(short[] in, int len) throws InterruptedException {
            for (int k = 0; k < len; k++) {
                int x = in[k];
                if (step == 1.0) {
                    emit(x);
                } else {
                    while (t <= index) {
                        double frac = t - (index - 1);
                        emit((int) Math.round(prev + (x - prev) * frac));
                        t += step;
                    }
                }
                prev = x;
                index++;
            }
        }

        private void emit(int v) throws InterruptedException {
            buf[n++] = (short) Math.max(-32768, Math.min(32767, v));
            if (n == buf.length) {
                out.put(buf.clone());
                n = 0;
            }
        }

        void flush() throws InterruptedException {
            if (n > 0) out.put(java.util.Arrays.copyOf(buf, n));
            n = 0;
        }
    }
}
