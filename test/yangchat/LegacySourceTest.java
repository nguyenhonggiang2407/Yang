package yangchat;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.*;
import org.junit.jupiter.api.Test;

class LegacySourceTest {
  @Test
  void preservedOriginalAndLauncherBranchMatchRecordedHashes() throws Exception {
    String manifest = Files.readString(Path.of("legacy/source-manifest.json"));
    Matcher records =
        Pattern.compile(
                "\\\"preserved\\\":\\s*\\\"([^\\\"]+)\\\".*?\\\"sha256\\\":\\s*\\\"([a-f0-9]{64})\\\"",
                Pattern.DOTALL)
            .matcher(manifest);
    int checked = 0;
    while (records.find()) {
      assertEquals(
          records.group(2),
          HexFormat.of()
              .formatHex(
                  MessageDigest.getInstance("SHA-256")
                      .digest(Files.readAllBytes(Path.of(records.group(1))))),
          records.group(1));
      checked++;
    }
    assertEquals(11, checked);
  }
}
