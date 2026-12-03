package yangchat.net;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** One small room. Every connection has a bounded writer queue and its own reader. */
public final class ChatServer implements AutoCloseable {
  public static final int MAX_CLIENTS = 16;
  private static final int MAX_OPEN_CONNECTIONS = 24;
  private final InetAddress bind;
  private final int requestedPort;
  private final Consumer<ChatEvent> listener;
  private final Object room = new Object();
  private final LinkedHashMap<String, Peer> clients = new LinkedHashMap<>();
  private final Set<Peer> open = ConcurrentHashMap.newKeySet();
  private final Semaphore slots = new Semaphore(MAX_OPEN_CONNECTIONS);
  private final AtomicBoolean used = new AtomicBoolean();
  private final AtomicBoolean running = new AtomicBoolean();
  private final AtomicBoolean closing = new AtomicBoolean();
  private volatile ServerSocket socket;
  private long sequence;

  public ChatServer(InetAddress bind, int port, boolean allowLan, Consumer<ChatEvent> listener) {
    if (bind == null || (!allowLan && !bind.isLoopbackAddress()))
      throw new IllegalArgumentException("Chỉ mở LAN khi đã bật tùy chọn LAN rõ ràng.");
    if (port < 0 || port > 65535) throw new IllegalArgumentException("Cổng không hợp lệ.");
    this.bind = bind;
    this.requestedPort = port;
    this.listener = listener == null ? event -> {} : listener;
  }

  /** Call from a background thread. Port zero chooses an ephemeral test port. */
  public synchronized void start() throws IOException {
    if (closing.get()) throw new IOException("Máy chủ đã đóng.");
    if (!used.compareAndSet(false, true))
      throw new IllegalStateException("Tạo server mới để khởi động lại.");
    ServerSocket listening = new ServerSocket();
    try {
      listening.setReuseAddress(true);
      listening.bind(new InetSocketAddress(bind, requestedPort), MAX_OPEN_CONNECTIONS);
      socket = listening;
      running.set(true);
      daemon("yangchat-accept", this::accept).start();
      emit(
          ChatEvent.Kind.INFO,
          "",
          "Đang nghe tại " + bind.getHostAddress() + ":" + port(),
          members());
    } catch (IOException | RuntimeException failed) {
      try {
        listening.close();
      } catch (IOException ignored) {
        /* Best-effort resource cleanup. */
      }
      throw failed;
    }
  }

  public int port() {
    ServerSocket current = socket;
    return current == null ? requestedPort : current.getLocalPort();
  }

  public boolean isRunning() {
    return running.get();
  }

  public List<String> members() {
    synchronized (room) {
      return clients.values().stream().map(peer -> peer.name).toList();
    }
  }

  private void accept() {
    while (running.get()) {
      try {
        Socket accepted = socket.accept();
        if (!slots.tryAcquire()) {
          accepted.close();
          continue;
        }
        Peer peer = new Peer(accepted);
        open.add(peer);
        if (!running.get()) {
          peer.closeTransport();
          continue;
        }
        daemon("yangchat-reader", () -> receive(peer)).start();
      } catch (IOException failure) {
        if (running.get())
          emit(ChatEvent.Kind.ERROR, "", "Không nhận được kết nối mới.", members());
      }
    }
  }

  private void receive(Peer peer) {
    try {
      peer.socket.setTcpNoDelay(true);
      peer.socket.setSendBufferSize(16 * 1024);
      peer.socket.setSoTimeout(5000);
      DataInputStream input = new DataInputStream(peer.socket.getInputStream());
      DataOutputStream output = new DataOutputStream(peer.socket.getOutputStream());
      Protocol.Frame hello = Protocol.read(input);
      if (hello.type() != Protocol.Type.HELLO) throw new IOException("Thiếu lời chào.");
      Protocol.requireFields(hello, 1);
      String name = Protocol.nickname(hello.fields().get(0));
      synchronized (room) {
        String key = name.toLowerCase(Locale.ROOT);
        if (!running.get()) {
          reject(output, "Máy chủ đã dừng.");
          return;
        }
        if (clients.size() >= MAX_CLIENTS) {
          reject(output, "Phòng đã đủ 16 thành viên.");
          return;
        }
        if (clients.containsKey(key)) {
          reject(output, "Tên này đang được sử dụng. Chọn tên khác.");
          return;
        }
        peer.name = name;
        peer.key = key;
        clients.put(key, peer);
        List<String> welcome = new ArrayList<>();
        welcome.add(name);
        welcome.add(Instant.now().toString());
        welcome.addAll(members());
        peer.offer(new Protocol.Frame(Protocol.Type.WELCOME, welcome));
        peer.writer = daemon("yangchat-writer", () -> write(peer, output));
        peer.writer.start();
        broadcastMembers();
        emit(ChatEvent.Kind.CONNECTED, name, name + " đã vào phòng.", members());
      }
      peer.socket.setSoTimeout(40000);
      while (running.get() && !peer.closed.get()) {
        Protocol.Frame frame = Protocol.read(input);
        if (frame.type() == Protocol.Type.PING) {
          Protocol.requireFields(frame, 0);
          peer.offer(Protocol.frame(Protocol.Type.PONG));
        } else if (frame.type() == Protocol.Type.SAY) {
          Protocol.requireFields(frame, 1);
          String text = Protocol.message(frame.fields().get(0));
          synchronized (room) {
            if (clients.get(peer.key) != peer || !running.get()) break;
            Instant time = Instant.now();
            Protocol.Frame message =
                Protocol.frame(
                    Protocol.Type.MESSAGE,
                    Long.toString(++sequence),
                    time.toString(),
                    peer.name,
                    text);
            broadcast(message);
            emit(new ChatEvent(ChatEvent.Kind.MESSAGE, peer.name, text, members(), time));
          }
        } else throw new IOException("Lệnh không hợp lệ.");
      }
    } catch (IOException | IllegalArgumentException invalidOrClosed) {
      // A failed/invalid peer only loses its own session; membership cleanup is in finally.
    } finally {
      peer.closeTransport();
      remove(peer);
    }
  }

  private static void reject(DataOutputStream output, String reason) throws IOException {
    Protocol.write(output, Protocol.frame(Protocol.Type.ERROR, Instant.now().toString(), reason));
  }

  private void write(Peer peer, DataOutputStream output) {
    try {
      while (!peer.closed.get()) {
        Protocol.Frame frame = peer.queue.take();
        Protocol.write(output, frame);
        if (frame.type() == Protocol.Type.STOP) break;
      }
    } catch (IOException | InterruptedException closedOrSlow) {
      if (closedOrSlow instanceof InterruptedException) Thread.currentThread().interrupt();
    } finally {
      peer.closeTransport();
      remove(peer);
    }
  }

  /** Caller holds room, preserving global message/member-event order. */
  private void broadcast(Protocol.Frame frame) {
    for (Peer peer : List.copyOf(clients.values())) peer.offer(frame);
  }

  private void broadcastMembers() {
    List<String> fields = new ArrayList<>();
    fields.add(Instant.now().toString());
    fields.addAll(members());
    broadcast(new Protocol.Frame(Protocol.Type.MEMBERS, fields));
    emit(ChatEvent.Kind.MEMBERS, "", "Danh sách thành viên đã cập nhật.", members());
  }

  private void remove(Peer peer) {
    synchronized (room) {
      if (peer.key == null || clients.get(peer.key) != peer) return;
      clients.remove(peer.key);
      if (running.get()) {
        broadcastMembers();
        emit(ChatEvent.Kind.DISCONNECTED, peer.name, peer.name + " đã rời phòng.", members());
      }
    }
  }

  /** Stops accepting immediately. Peers get a best-effort STOP then are closed within 250ms. */
  @Override
  public synchronized void close() {
    closing.set(true);
    if (!running.getAndSet(false)) return;
    ServerSocket current = socket;
    if (current != null)
      try {
        current.close();
      } catch (IOException ignored) {
        /* Already stopped. */
      }
    List<Peer> snapshot = List.copyOf(open);
    synchronized (room) {
      for (Peer peer : snapshot) {
        if (peer.name == null) peer.closeTransport();
        else
          peer.offer(
              Protocol.frame(Protocol.Type.STOP, Instant.now().toString(), "Máy chủ đã dừng."));
      }
      clients.clear();
    }
    emit(ChatEvent.Kind.MEMBERS, "", "Phòng đã đóng.", List.of());
    emit(ChatEvent.Kind.DISCONNECTED, "", "Máy chủ đã dừng.", List.of());
    daemon(
            "yangchat-stop-cleanup",
            () -> {
              try {
                Thread.sleep(250);
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
              }
              snapshot.forEach(Peer::closeTransport);
            })
        .start();
  }

  private void emit(ChatEvent.Kind kind, String sender, String text, List<String> members) {
    emit(new ChatEvent(kind, sender, text, members, Instant.now()));
  }

  private void emit(ChatEvent event) {
    try {
      listener.accept(event);
    } catch (RuntimeException ignored) {
      /* UI observers cannot kill the room. */
    }
  }

  static Thread daemon(String name, Runnable task) {
    Thread thread = new Thread(task, name);
    thread.setDaemon(true);
    return thread;
  }

  private final class Peer {
    private final Socket socket;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final ArrayBlockingQueue<Protocol.Frame> queue =
        new ArrayBlockingQueue<>(Protocol.QUEUE_CAPACITY);
    private String name;
    private String key;
    private volatile Thread writer;

    Peer(Socket socket) {
      this.socket = socket;
    }

    void offer(Protocol.Frame frame) {
      if (!closed.get() && !queue.offer(frame)) closeTransport();
    }

    void closeTransport() {
      if (!closed.compareAndSet(false, true)) return;
      try {
        socket.close();
      } catch (IOException ignored) {
        /* Already disconnected. */
      }
      Thread currentWriter = writer;
      if (currentWriter != null) currentWriter.interrupt();
      queue.clear();
      open.remove(this);
      slots.release();
    }
  }
}
