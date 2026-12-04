package yangchat.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** An explicit local export; never replaces an existing file. */
final class TranscriptExport {
  private TranscriptExport() {}

  static void writeNew(Path destination, String snapshot) throws IOException {
    Files.writeString(destination, snapshot, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
        StandardOpenOption.WRITE);
  }
}
