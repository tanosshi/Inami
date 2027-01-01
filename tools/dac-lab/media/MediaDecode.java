package androidx.media3.decoder.ffmpeg;

import android.content.Context;
import android.media.MediaFormat;
import android.net.Uri;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import androidx.media3.inspector.MediaExtractorCompat;
import com.tanos.inami.playback.audio.ChannelLayout;
import com.tanos.inami.playback.audio.ChannelRemap;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Decodes real songs with the same Media3 extractors, FFmpeg library and decoder classes as the app, into the raw float files that
 * DacLabMain --media plays. It sits in Media3's package because its decoder class is package-private.
 */
public final class MediaDecode {
  private static final int MAX_SECONDS = 20;
  private static final int PLAYED_SECONDS = 2;

  public static void main(String[] args) throws Exception {
    android.os.Looper.prepareMainLooper();
    Object thread = Class.forName("android.app.ActivityThread").getMethod("systemMain").invoke(null);
    Context context = (Context) thread.getClass().getMethod("getSystemContext").invoke(thread);
    File[] files = new File(args[0]).listFiles();
    Arrays.sort(files);
    for (File file : files) {
      if (file.getName().endsWith(".pcm")) continue;
      String result;
      try {
        result = decode(context, file, new File(args[1], file.getName() + ".pcm"));
      } catch (Throwable error) {
        result = "ERROR " + error;
      }
      System.out.println("DECODE " + file.getName() + " " + result);
    }
    System.out.flush();
    System.exit(0);
  }

  /** Test clips often start in silence, so the loudest two seconds are played. */
  private static int loudest(ByteBuffer audio, int rate, int channels) {
    int blocks = audio.remaining() / (4 * channels * (rate / 10));
    double[] energy = new double[blocks + 1];
    for (int block = 0; block < blocks; block++) {
      double sum = 0;
      for (int i = 0; i < rate / 10 * channels; i++) {
        float sample = audio.getFloat((block * (rate / 10) * channels + i) * 4);
        sum += sample * sample;
      }
      energy[block + 1] = energy[block] + sum;
    }
    int window = PLAYED_SECONDS * 10;
    int best = 0;
    for (int block = 0; block + window <= blocks; block++) {
      if (energy[block + window] - energy[block] > energy[best + window] - energy[best]) best = block;
    }
    return best * (rate / 10);
  }

  private static String decode(Context context, File file, File target) throws Exception {
    MediaExtractorCompat extractor = new MediaExtractorCompat(context);
    extractor.setDataSource(Uri.fromFile(file), 0);
    int track = 0;
    while (!extractor.getTrackFormat(track).getString(MediaFormat.KEY_MIME).startsWith("audio/")) track++;
    MediaFormat media = extractor.getTrackFormat(track);
    String mime = media.getString(MediaFormat.KEY_MIME);
    if (!FfmpegLibrary.supportsFormat(mime)) return "NO-DECODER " + mime;
    Format format = new Format.Builder().setSampleMimeType(mime)
        .setChannelCount(media.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        .setSampleRate(media.getInteger(MediaFormat.KEY_SAMPLE_RATE)).build();
    extractor.selectTrack(track);
    LayoutAudioDecoder decoder = new LayoutAudioDecoder(format, 4, 1 << 20, true);
    byte[] audio = read(extractor, decoder, MAX_SECONDS);
    int channels = decoder.getChannelCount();
    int rate = decoder.getSampleRate();
    long mask = decoder.getChannelMask();
    if (audio.length == 0) return "ERROR silent";
    decoder.flush();
    extractor.seekTo(0, MediaExtractorCompat.SEEK_TO_CLOSEST_SYNC);
    byte[] again = read(extractor, decoder, 1);
    decoder.release();
    if (again.length == 0) return "ERROR silent after a seek";
    boolean lossless = mime.equals(MimeTypes.AUDIO_TRUEHD);
    int compared = Math.min(again.length, audio.length);
    if (lossless && !Arrays.equals(Arrays.copyOf(again, compared), Arrays.copyOf(audio, compared))) return "ERROR different after a seek";
    int frame = 4 * channels;
    int start = loudest(ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN), rate, channels);
    byte[] played = Arrays.copyOfRange(audio, start * frame, start * frame + Math.min(audio.length - start * frame, PLAYED_SECONDS * rate * frame));
    write(target, rate, channels, start, played);
    String layout = " mask 0x" + Long.toHexString(mask);
    ChannelRemap remap = ChannelLayout.INSTANCE.remapFor(mask, channels);
    if (remap != null) {
      int frames = played.length / frame;
      byte[] common = new byte[frames * remap.getOutputChannels() * 4];
      remap.remap(played, common, frames, 4, true);
      write(new File(target.getPath().replace(".pcm", ".layout.pcm")), rate, remap.getOutputChannels(), start, common);
      layout += " played as " + remap.getOutputChannels() + " ch";
    }
    return "OK " + mime + " declared " + format.channelCount + " ch, decoded " + channels + " ch " + rate + " Hz "
        + audio.length / frame + " frames," + layout + ", seek ok";
  }

  private static void write(File target, int rate, int channels, int start, byte[] audio) throws Exception {
    try (DataOutputStream out = new DataOutputStream(new FileOutputStream(target))) {
      out.write(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(rate).putInt(channels).putInt(start).array());
      out.write(audio);
    }
  }

  private static byte[] read(MediaExtractorCompat extractor, LayoutAudioDecoder decoder, int seconds) throws Exception {
    ByteArrayOutputStream pcm = new ByteArrayOutputStream();
    boolean finished = false;
    long idleSince = System.nanoTime();
    while (true) {
      DecoderInputBuffer input = finished ? null : decoder.dequeueInputBuffer();
      if (input != null) {
        int size = (int) extractor.getSampleSize();
        if (size <= 0) {
          input.setFlags(androidx.media3.common.C.BUFFER_FLAG_END_OF_STREAM);
          finished = true;
        } else {
          input.ensureSpaceForWrite(size);
          extractor.readSampleData(input.data, 0);
          input.data.position(0);
          input.data.limit(size);
          input.timeUs = extractor.getSampleTime();
          extractor.advance();
        }
        decoder.queueInputBuffer(input);
      }
      SimpleDecoderOutputBuffer output = decoder.dequeueOutputBuffer();
      if (output == null) {
        if (System.nanoTime() - idleSince > 5_000_000_000L) throw new IllegalStateException("stuck after " + pcm.size() + " bytes");
        Thread.sleep(1);
        continue;
      }
      idleSince = System.nanoTime();
      boolean end = output.isEndOfStream();
      if (!end && output.data != null) {
        byte[] bytes = new byte[output.data.remaining()];
        output.data.get(bytes);
        pcm.write(bytes);
      }
      output.release();
      int channels = decoder.getChannelCount();
      if (end || channels > 0 && pcm.size() >= seconds * decoder.getSampleRate() * channels * 4) break;
    }
    return pcm.toByteArray();
  }
}
