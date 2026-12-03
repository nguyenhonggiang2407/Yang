package yangchat.net;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ProtocolException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Versioned, bounded framing over the original project's readUTF/writeUTF TCP idea. Base64 fields
 * keep Unicode, newlines and tabs separate from the frame delimiters. This is a new protocol;
 * legacy one-client windows cannot join a YangChat room.
 */
final class Protocol {
  static final int MAX_WIRE_CHARS = 12_000;
  static final int QUEUE_CAPACITY = 128;

  enum Type {
    HELLO,
    WELCOME,
    SAY,
    MESSAGE,
    MEMBERS,
    INFO,
    ERROR,
    STOP,
    PING,
    PONG
  }

  record Frame(Type type, List<String> fields) {
    Frame {
      fields = List.copyOf(fields);
    }
  }

  private Protocol() {}

  static Frame frame(Type type, String... fields) {
    return new Frame(type, List.of(fields));
  }

  static void write(DataOutputStream output, Frame frame) throws IOException {
    StringBuilder encoded = new StringBuilder("YC1\t").append(frame.type().name());
    for (String field : frame.fields()) {
      encoded
          .append('\t')
          .append(Base64.getEncoder().encodeToString(field.getBytes(StandardCharsets.UTF_8)));
    }
    if (encoded.length() > MAX_WIRE_CHARS) throw new ProtocolException("Khung tin quá lớn.");
    output.writeUTF(encoded.toString());
    output.flush();
  }

  static Frame read(DataInputStream input) throws IOException {
    String encoded = input.readUTF(); // Java's prefix already bounds allocation to 65,535 bytes.
    if (encoded.length() > MAX_WIRE_CHARS) throw new ProtocolException("Khung tin quá lớn.");
    String[] parts = encoded.split("\t", -1);
    if (parts.length < 2 || parts.length > 24 || !parts[0].equals("YC1"))
      throw new ProtocolException("Phiên bản hoặc khung tin không hợp lệ.");
    try {
      Type type = Type.valueOf(parts[1]);
      List<String> fields = new ArrayList<>();
      for (int index = 2; index < parts.length; index++) {
        byte[] bytes = Base64.getDecoder().decode(parts[index]);
        fields.add(
            StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString());
      }
      return new Frame(type, fields);
    } catch (IllegalArgumentException | CharacterCodingException invalid) {
      throw new ProtocolException("Khung tin không hợp lệ.");
    }
  }

  static void requireFields(Frame frame, int count) throws ProtocolException {
    if (frame.fields().size() != count) throw new ProtocolException("Số trường không hợp lệ.");
  }

  static String nickname(String input) {
    if (input == null || !wellFormed(input))
      throw new IllegalArgumentException("Tên thành viên không hợp lệ.");
    String name = Normalizer.normalize(input.strip(), Normalizer.Form.NFC);
    if (name.isEmpty()
        || name.length() > ChatClient.MAX_NICKNAME_LENGTH
        || name.codePoints()
            .anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)) {
      throw new IllegalArgumentException("Tên cần 1–20 ký tự, không chứa ký tự điều khiển.");
    }
    return name;
  }

  static String message(String input) {
    if (input == null || !wellFormed(input))
      throw new IllegalArgumentException("Tin nhắn không hợp lệ.");
    String message = input.replace("\r\n", "\n").replace('\r', '\n').strip();
    if (message.isEmpty()
        || message.length() > ChatClient.MAX_MESSAGE_LENGTH
        || message
            .codePoints()
            .anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\t')) {
      throw new IllegalArgumentException(
          "Tin nhắn cần 1–1.000 ký tự, không chứa ký tự điều khiển.");
    }
    return message;
  }

  private static boolean wellFormed(String value) {
    for (int index = 0; index < value.length(); index++) {
      char item = value.charAt(index);
      if (Character.isHighSurrogate(item)) {
        if (++index >= value.length() || !Character.isLowSurrogate(value.charAt(index)))
          return false;
      } else if (Character.isLowSurrogate(item)) return false;
    }
    return true;
  }
}
