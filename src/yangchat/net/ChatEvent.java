package yangchat.net;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Immutable application event. Listeners run on transport threads, not Swing EDT. */
public record ChatEvent(Kind kind, String sender, String text, List<String> members, Instant time) {
  public enum Kind {
    CONNECTED,
    DISCONNECTED,
    MESSAGE,
    MEMBERS,
    INFO,
    ERROR
  }

  public ChatEvent {
    Objects.requireNonNull(kind);
    sender = sender == null ? "" : sender;
    text = text == null ? "" : text;
    members = members == null ? List.of() : List.copyOf(members);
    time = time == null ? Instant.now() : time;
  }
}
