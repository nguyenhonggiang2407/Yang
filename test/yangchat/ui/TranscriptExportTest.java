package yangchat.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TranscriptExportTest {
  @TempDir Path directory;

  @Test
  void exportsUnicodeExactlyAndNeverOverwritesAnExistingFile() throws Exception {
    Path file = directory.resolve("Hội thoại thử.txt");
    String transcript = "Bình: Xin chào 🌿\nAn: Dòng thứ hai\n";
    TranscriptExport.writeNew(file, transcript);
    assertEquals(transcript, Files.readString(file, StandardCharsets.UTF_8));
    assertThrows(FileAlreadyExistsException.class, () -> TranscriptExport.writeNew(file, "new"));
    assertEquals(transcript, Files.readString(file, StandardCharsets.UTF_8));
  }
}
