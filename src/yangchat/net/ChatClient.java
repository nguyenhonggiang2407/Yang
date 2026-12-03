package yangchat.net;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Single-use connection. Create a new instance for an explicit reconnect; never replay messages.
 */
public final class ChatClient implements AutoCloseable {
  public static final int MAX_MESSAGE_LENGTH = 1000;
  public static final int MAX_NICKNAME_LENGTH = 20;
  private final Consumer<ChatEvent> listener;
  private final Object lifecycle = new Object();
  private final AtomicBoolean used = new AtomicBoolean();
  private final AtomicBoolean terminated = new AtomicBoolean();
  private final ArrayBlockingQueue<Protocol.Frame> queue =
      new ArrayBlockingQueue<>(Protocol.QUEUE_CAPACITY);
  private volatile boolean connected;
  private volatile Socket socket;
  private volatile Thread writer;
  private volatile ScheduledExecutorService heartbeat;

  public ChatClient(Consumer<ChatEvent> listener) {
    this.listener = listener == null ? event -> {} : listener;
  }

  /** Blocking connect/handshake, intended for an IO worker rather than the Swing EDT. */
  public void connect(String host, int port, String nickname) throws IOException {
    String name = Protocol.nickname(nickname);
    if (host == null || host.isBlank() || host.length() > 253 || port < 1 || port > 65535)
      throw new IllegalArgumentException("Địa chỉ hoặc cổng không hợp lệ.");
    if (!used.compareAndSet(false, true))
      throw new IllegalStateException("Tạo client mới để kết nối lại.");
    Socket pending = new Socket();
    synchronized (lifecycle) {
      if (terminated.get()) {
        pending.close();
        throw new IOException("Kết nối đã bị hủy.");
      }
      socket = pending; // close() can cancel an in-flight connection or handshake.
    }
    try {
      pending.connect(new InetSocketAddress(host.strip(), port), 5000);
      pending.setTcpNoDelay(true);
      pending.setSoTimeout(5000);
      DataInputStream input = new DataInputStream(pending.getInputStream());
      DataOutputStream output = new DataOutputStream(pending.getOutputStream());
      Protocol.write(output, Protocol.frame(Protocol.Type.HELLO, name));
      Protocol.Frame welcome = Protocol.read(input);
      if (welcome.type() == Protocol.Type.ERROR) {
        Protocol.requireFields(welcome, 2);
        throw new IOException(welcome.fields().get(1));
      }
      if (welcome.type() != Protocol.Type.WELCOME
          || welcome.fields().size() < 2
          || welcome.fields().size() > ChatServer.MAX_CLIENTS + 2
          || !name.equals(welcome.fields().get(0)))
        throw new IOException("Máy chủ không trả lời đúng giao thức YangChat.");
      Instant time = Instant.parse(welcome.fields().get(1));
      List<String> members = validateMembers(welcome.fields().subList(2, welcome.fields().size()));
      synchronized (lifecycle) {
        if (terminated.get()) throw new IOException("Kết nối đã bị hủy.");
        connected = true;
        // close() uses this same lock, so CONNECTED cannot be emitted after cancellation.
        emit(new ChatEvent(ChatEvent.Kind.CONNECTED, name, "Đã vào phòng.", members, time));
        emit(new ChatEvent(ChatEvent.Kind.MEMBERS, "", "Thành viên trong phòng.", members, time));
        if (terminated.get()) throw new IOException("Kết nối đã bị hủy.");
        pending.setSoTimeout(35000);
        writer = ChatServer.daemon("yangchat-client-writer", () -> write(output));
        writer.start();
        heartbeat =
            Executors.newSingleThreadScheduledExecutor(
                task -> ChatServer.daemon("yangchat-heartbeat", task));
        heartbeat.scheduleAtFixedRate(
            () -> {
              if (connected && !queue.offer(Protocol.frame(Protocol.Type.PING)))
                terminate("Hàng gửi đã đầy; hãy kết nối lại.", true);
            },
            10,
            10,
            TimeUnit.SECONDS);
        ChatServer.daemon("yangchat-client-reader", () -> read(input)).start();
      }
    } catch (IOException | RuntimeException failure) {
      terminate(
          failure.getMessage() == null ? "Không kết nối được máy chủ." : failure.getMessage(),
          true);
      if (failure instanceof IOException io) throw io;
      throw new IOException("Máy chủ trả dữ liệu không hợp lệ.", failure);
    }
  }

  /** Enqueues once. The UI should display a message only when the server echoes it back. */
  public void send(String text) throws IOException {
    String checked = Protocol.message(text);
    synchronized (lifecycle) {
      if (!connected || terminated.get())
        throw new IOException("Chưa kết nối. Hãy vào phòng trước khi gửi.");
      if (!queue.offer(Protocol.frame(Protocol.Type.SAY, checked)))
        throw new IOException("Hàng gửi đang đầy. Tin này chưa được gửi; hãy thử lại sau.");
    }
  }

  public boolean isConnected() {
    return connected && !terminated.get();
  }

  private void write(DataOutputStream output) {
    try {
      while (!terminated.get()) Protocol.write(output, queue.take());
    } catch (IOException | InterruptedException closedOrFailed) {
      if (closedOrFailed instanceof InterruptedException) Thread.currentThread().interrupt();
      terminate("Mất kết nối khi gửi. Tin chưa được máy chủ xác nhận có thể chưa tới phòng.", true);
    }
  }

  private void read(DataInputStream input) {
    try {
      while (!terminated.get()) {
        Protocol.Frame frame = Protocol.read(input);
        List<String> fields = frame.fields();
        switch (frame.type()) {
          case MESSAGE -> {
            Protocol.requireFields(frame, 4);
            Long.parseLong(fields.get(0));
            emit(
                new ChatEvent(
                    ChatEvent.Kind.MESSAGE,
                    Protocol.nickname(fields.get(2)),
                    Protocol.message(fields.get(3)),
                    List.of(),
                    Instant.parse(fields.get(1))));
          }
          case MEMBERS -> {
            if (fields.isEmpty() || fields.size() > ChatServer.MAX_CLIENTS + 1)
              throw new IOException("Danh sách thành viên không hợp lệ.");
            emit(
                new ChatEvent(
                    ChatEvent.Kind.MEMBERS,
                    "",
                    "Danh sách thành viên đã cập nhật.",
                    validateMembers(fields.subList(1, fields.size())),
                    Instant.parse(fields.get(0))));
          }
          case PONG -> Protocol.requireFields(frame, 0);
          case STOP -> {
            Protocol.requireFields(frame, 2);
            terminate(fields.get(1), false);
            return;
          }
          default -> throw new IOException("Máy chủ gửi lệnh không hợp lệ.");
        }
      }
    } catch (IOException | RuntimeException failure) {
      terminate("Máy chủ đã dừng hoặc kết nối bị gián đoạn. Bạn có thể kết nối lại.", true);
    }
  }

  private static List<String> validateMembers(List<String> names) throws IOException {
    List<String> checked = names.stream().map(Protocol::nickname).toList();
    if (checked.stream().map(name -> name.toLowerCase(java.util.Locale.ROOT)).distinct().count()
        != checked.size()) throw new IOException("Danh sách thành viên trùng lặp.");
    return checked;
  }

  @Override
  public void close() {
    terminate("Bạn đã rời phòng.", false);
  }

  private void terminate(String reason, boolean failure) {
    synchronized (lifecycle) {
      if (!terminated.compareAndSet(false, true)) return;
      connected = false;
      ScheduledExecutorService currentHeartbeat = heartbeat;
      if (currentHeartbeat != null) currentHeartbeat.shutdownNow();
      Socket current = socket;
      if (current != null)
        try {
          current.close();
        } catch (IOException ignored) {
          /* Already closed. */
        }
      Thread currentWriter = writer;
      if (currentWriter != null) currentWriter.interrupt();
      queue.clear();
      if (failure) emit(new ChatEvent(ChatEvent.Kind.ERROR, "", reason, List.of(), Instant.now()));
      emit(new ChatEvent(ChatEvent.Kind.DISCONNECTED, "", reason, List.of(), Instant.now()));
    }
  }

  private void emit(ChatEvent event) {
    try {
      listener.accept(event);
    } catch (RuntimeException ignored) {
      /* UI observers cannot kill transport. */
    }
  }
}
