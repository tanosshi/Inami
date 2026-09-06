import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import uk.co.caprica.vlcj.factory.MediaPlayerFactory;
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery;
import uk.co.caprica.vlcj.player.base.MediaPlayer;

/** Run against the release image's jars to catch reflection and native discovery stripped by ProGuard. */
public final class PackagedAudioSmoke {
    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0]);
        Path directory = Files.createDirectories(Path.of(args[1]));
        Path audio = directory.resolve("packaged-audio-smoke.wav");
        Files.copy(source, audio, StandardCopyOption.REPLACE_EXISTING);
        if (FieldKey.class.getEnumConstants() == null) throw new AssertionError("Audio tag enum constants stripped");
        var file = AudioFileIO.read(audio.toFile());
        var tag = file.getTagOrCreateAndSetDefault();
        tag.setField(FieldKey.TITLE, "Packaged metadata smoke");
        tag.setField(FieldKey.LYRICS, "Packaged lyrics smoke");
        AudioFileIO.write(file);
        var written = AudioFileIO.read(audio.toFile()).getTag();
        if (!"Packaged metadata smoke".equals(written.getFirst(FieldKey.TITLE)) ||
            !"Packaged lyrics smoke".equals(written.getFirst(FieldKey.LYRICS))) {
            throw new AssertionError("Packaged audio metadata did not round-trip");
        }
        System.out.println("PASS packaged audio tag read/write and enum reflection");
        new NativeDiscovery().discover();
        MediaPlayerFactory factory = new MediaPlayerFactory("--no-video", "--quiet", "--no-stats");
        MediaPlayer player = null;
        try {
            player = factory.mediaPlayers().newMediaPlayer();
            if (!player.media().play(audio.toAbsolutePath().toString())) throw new AssertionError("VLC rejected WAV");
            long deadline = System.nanoTime() + 4_000_000_000L;
            boolean played = false;
            while (System.nanoTime() < deadline) {
                if (player.status().isPlaying() && player.status().time() > 0) { played = true; break; }
                Thread.sleep(100);
            }
            if (!played) throw new AssertionError("VLC playback did not advance");
            System.out.println("PASS packaged VLC discovery, JNA, and advancing playback");
        } finally {
            if (player != null) player.release();
            factory.release();
        }
    }
}
