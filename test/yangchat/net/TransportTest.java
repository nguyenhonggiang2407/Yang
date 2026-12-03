package yangchat.net;

import static org.junit.jupiter.api.Assertions.*;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(15)
class TransportTest {
  private final List<AutoCloseable> resources = new ArrayList<>();
  private final InetAddress loopback = InetAddress.getLoopbackAddress();

  @AfterEach
  void closeAll() throws Exception {
    Collections.reverse(resources);
    for (AutoCloseable resource : resources) resource.close();
  }

  private <T extends AutoCloseable> T keep(T resource) {
    resources.add(resource);
    return resource;
  }

  private ChatServer server() throws IOException {
    ChatServer server = keep(new ChatServer(loopback, 0, false, null));
    server.start();
    return server;
  }

  private Probe client(ChatServer server, String name) throws IOException {
    Probe probe = new Probe();
    keep(probe.client);
    probe.client.connect(loopback.getHostAddress(), server.port(), name);
    return probe;
  }

  private static void await(BooleanSupplier condition, String label) throws InterruptedException {
    long end = System.nanoTime() + Duration.ofSeconds(5).toNanos();
    while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(10);
    assertTrue(condition.getAsBoolean(), label);
  }

  private static final class Probe {
    final CopyOnWriteArrayList<ChatEvent> events = new CopyOnWriteArrayList<>();
    final ChatClient client = new ChatClient(events::add);

    List<String> messages() {
      return events.stream()
          .filter(event -> event.kind() == ChatEvent.Kind.MESSAGE)
          .map(event -> event.sender() + ":" + event.text())
          .toList();
    }

    List<String> latestMembers() {
      return events.stream()
          .filter(event -> event.kind() == ChatEvent.Kind.MEMBERS)
          .reduce((first, second) -> second)
          .map(ChatEvent::members)
          .orElse(List.of());
    }
  }

  @Test
  void threeClientsShareUnicodeMultilineMessagesAndMembership() throws Exception {
    ChatServer server = server();
    Probe an = client(server, "An");
    Probe binh = client(server, "Bình");
    Probe chi = client(server, "Chi");
    List<Probe> all = List.of(an, binh, chi);
    await(
        () ->
            all.stream()
                .allMatch(p -> Set.copyOf(p.latestMembers()).equals(Set.of("An", "Bình", "Chi"))),
        "all clients see three actual members");
    an.client.send("Xin chào cả phòng 🌿\nDòng thứ hai\tViệt Nam");
    await(
        () -> all.stream().allMatch(p -> p.messages().size() == 1),
        "all clients, including sender, receive server echo");
    assertEquals(an.messages(), binh.messages());
    assertEquals(an.messages(), chi.messages());
    assertEquals("An:Xin chào cả phòng 🌿\nDòng thứ hai\tViệt Nam", an.messages().get(0));
  }

  @Test
  void concurrentSendersObserveTheSameGlobalOrderWithoutDuplicates() throws Exception {
    ChatServer server = server();
    List<Probe> all = List.of(client(server, "An"), client(server, "Bình"), client(server, "Chi"));
    List<Thread> producers = new ArrayList<>();
    for (int index = 0; index < all.size(); index++) {
      final int sender = index;
      Thread thread =
          new Thread(
              () -> {
                for (int message = 0; message < 12; message++) {
                  try {
                    all.get(sender).client.send("tin-" + sender + "-" + message);
                  } catch (IOException failure) {
                    throw new AssertionError(failure);
                  }
                }
              });
      producers.add(thread);
      thread.start();
    }
    for (Thread producer : producers) producer.join(3000);
    await(
        () -> all.stream().allMatch(probe -> probe.messages().size() == 36),
        "36 messages delivered to every client");
    assertEquals(36, Set.copyOf(all.get(0).messages()).size());
    assertEquals(all.get(0).messages(), all.get(1).messages());
    assertEquals(all.get(0).messages(), all.get(2).messages());
  }

  @Test
  void leavingReleasesTheNameAndRejoiningDoesNotReplayPastMessages() throws Exception {
    ChatServer server = server();
    Probe an = client(server, "An"), binh = client(server, "Bình"), chi = client(server, "Chi");
    an.client.send("Trước khi rời");
    await(() -> binh.messages().size() == 1 && chi.messages().size() == 1, "initial delivery");
    binh.client.close();
    await(() -> server.members().equals(List.of("An", "Chi")), "server removes departed client");
    await(() -> an.latestMembers().equals(List.of("An", "Chi")), "remaining clients see departure");
    Probe rejoined = client(server, "Bình");
    assertEquals(
        List.of(), rejoined.messages(), "no persisted history or automatic replay is claimed");
    rejoined.client.send("Tôi đã vào lại");
    await(
        () ->
            an.messages().size() == 2
                && chi.messages().size() == 2
                && rejoined.messages().size() == 1,
        "rejoined session exchanges messages");
    assertEquals(1, binh.messages().size(), "closed session receives no further message");
  }

  @Test
  void serverStopDisconnectsEveryClientAndNewServerAcceptsManualReconnect() throws Exception {
    ChatServer old = server();
    List<Probe> probes = List.of(client(old, "An"), client(old, "Bình"), client(old, "Chi"));
    int port = old.port();
    old.close();
    await(
        () -> probes.stream().noneMatch(p -> p.client.isConnected()),
        "all clients detect server stop");
    for (Probe probe : probes) {
      assertThrows(IOException.class, () -> probe.client.send("không gửi"));
      assertEquals(
          1, probe.events.stream().filter(e -> e.kind() == ChatEvent.Kind.DISCONNECTED).count());
    }
    ChatServer restarted = keep(new ChatServer(loopback, port, false, null));
    restarted.start();
    Probe fresh = client(restarted, "An");
    fresh.client.send("Kết nối lại thủ công");
    await(() -> fresh.messages().size() == 1, "new session sends after server restart");
  }

  @Test
  void duplicateNamesAreRejectedCaseInsensitivelyAfterUnicodeNormalization() throws Exception {
    ChatServer server = server();
    Probe first = client(server, "Bình");
    ChatClient duplicate = keep(new ChatClient(null));
    IOException failure =
        assertThrows(
            IOException.class,
            () -> duplicate.connect(loopback.getHostAddress(), server.port(), "BÌNH"));
    assertTrue(failure.getMessage().contains("Tên này"));
    assertEquals(List.of("Bình"), server.members());
    assertTrue(first.client.isConnected());
  }

  @Test
  void capacityIsSixteenJoinedClientsAndAnExtraClientCannotEvictThem() throws Exception {
    ChatServer server = server();
    for (int index = 0; index < ChatServer.MAX_CLIENTS; index++) client(server, "Khách " + index);
    ChatClient extra = keep(new ChatClient(null));
    IOException failure =
        assertThrows(
            IOException.class,
            () -> extra.connect(loopback.getHostAddress(), server.port(), "Khách thêm"));
    assertTrue(failure.getMessage().contains("16"));
    assertEquals(16, server.members().size());
  }

  @Test
  void localValidationKeepsInvalidNamesAndMessagesOutOfTheRoom() throws Exception {
    ChatServer server = server();
    for (String invalid : List.of("", " ", "a".repeat(21), "A\nB", "A\u202eB", "\ud800")) {
      ChatClient rejected = keep(new ChatClient(null));
      assertThrows(
          IllegalArgumentException.class,
          () -> rejected.connect(loopback.getHostAddress(), server.port(), invalid));
    }
    Probe probe = client(server, "An");
    for (String invalid : List.of("", " ", "a".repeat(1001), "\ud800", "ẩn\u0000ký tự"))
      assertThrows(IllegalArgumentException.class, () -> probe.client.send(invalid));
    assertEquals(List.of(), probe.messages());
    probe.client.send("a".repeat(1000));
    await(() -> probe.messages().size() == 1, "maximum-sized valid message still works");
    assertTrue(probe.client.isConnected());
  }

  @Test
  void malformedUnauthenticatedPeerDoesNotBreakHealthyRoomClients() throws Exception {
    ChatServer server = server();
    Probe an = client(server, "An"), binh = client(server, "Bình");
    try (Socket malformed = new Socket(loopback, server.port())) {
      malformed.setSoTimeout(3000);
      new DataOutputStream(malformed.getOutputStream()).writeUTF("not-yangchat");
      assertEquals(-1, malformed.getInputStream().read());
    }
    an.client.send("Phòng vẫn hoạt động");
    await(() -> binh.messages().size() == 1, "healthy peer receives after malformed connection");
    assertEquals(List.of("An", "Bình"), server.members());
  }

  @Test
  void oversizedWireMessageOnlyDisconnectsItsSender() throws Exception {
    ChatServer server = server();
    Probe an = client(server, "An");
    try (Socket malformed = new Socket(loopback, server.port())) {
      DataInputStream input = new DataInputStream(malformed.getInputStream());
      DataOutputStream output = new DataOutputStream(malformed.getOutputStream());
      Protocol.write(output, Protocol.frame(Protocol.Type.HELLO, "Raw"));
      assertEquals(Protocol.Type.WELCOME, Protocol.read(input).type());
      Protocol.write(output, Protocol.frame(Protocol.Type.SAY, "x".repeat(1001)));
      await(() -> server.members().equals(List.of("An")), "bad sender removed");
    }
    an.client.send("Vẫn gửi được");
    await(() -> an.messages().size() == 1, "healthy connection remains usable");
  }

  @Test
  void closeCancelsAnInFlightHandshakeWithoutLateConnectedCallback() throws Exception {
    ServerSocket fake = keep(new ServerSocket(0, 1, loopback));
    CountDownLatch accepted = new CountDownLatch(1), release = new CountDownLatch(1);
    Thread fakeServer =
        new Thread(
            () -> {
              try (Socket socket = fake.accept()) {
                Protocol.read(new DataInputStream(socket.getInputStream()));
                accepted.countDown();
                release.await(5, TimeUnit.SECONDS);
              } catch (IOException | InterruptedException ignored) {
                /* Owned fixture cleanup. */
              }
            });
    fakeServer.setDaemon(true);
    fakeServer.start();
    Probe probe = new Probe();
    keep(probe.client);
    AtomicReference<Throwable> result = new AtomicReference<>();
    Thread connector =
        new Thread(
            () -> {
              try {
                probe.client.connect(loopback.getHostAddress(), fake.getLocalPort(), "An");
              } catch (Throwable failure) {
                result.set(failure);
              }
            });
    connector.start();
    try {
      assertTrue(accepted.await(3, TimeUnit.SECONDS));
      probe.client.close();
      connector.join(1500);
      assertFalse(connector.isAlive(), "socket close unblocks handshake worker");
      assertInstanceOf(IOException.class, result.get());
      assertFalse(probe.client.isConnected());
      assertEquals(
          0, probe.events.stream().filter(e -> e.kind() == ChatEvent.Kind.CONNECTED).count());
      assertEquals(
          1, probe.events.stream().filter(e -> e.kind() == ChatEvent.Kind.DISCONNECTED).count());
    } finally {
      release.countDown();
      fakeServer.join(1000);
      connector.join(1000);
    }
  }

  @Test
  void closingBeforeStartOrConnectCannotResurrectAWindowSession() throws Exception {
    ChatServer server = keep(new ChatServer(loopback, 0, false, null));
    server.close();
    assertThrows(IOException.class, server::start);
    assertFalse(server.isRunning());
    Probe probe = new Probe();
    keep(probe.client);
    probe.client.close();
    assertThrows(
        IOException.class, () -> probe.client.connect(loopback.getHostAddress(), 1201, "An"));
    assertEquals(
        0, probe.events.stream().filter(e -> e.kind() == ChatEvent.Kind.CONNECTED).count());
  }

  @Test
  void explicitReconnectUsesANewClientAndDoesNotReuseAnActiveInstance() throws Exception {
    ChatServer server = server();
    Probe probe = client(server, "An");
    assertThrows(
        IllegalStateException.class,
        () -> probe.client.connect(loopback.getHostAddress(), server.port(), "An"));
    probe.client.send("Phiên đầu còn dùng được");
    await(
        () -> probe.messages().size() == 1, "failed double-connect cannot corrupt active session");
  }

  @Test
  void serverRequiresExplicitLanOptInAndReportsOccupiedPort() throws Exception {
    assertThrows(
        IllegalArgumentException.class,
        () -> new ChatServer(InetAddress.getByName("0.0.0.0"), 1201, false, null));
    keep(new ChatServer(InetAddress.getByName("0.0.0.0"), 1201, true, null));
    try (ServerSocket busy = new ServerSocket(0, 1, loopback)) {
      ChatServer rejected = keep(new ChatServer(loopback, busy.getLocalPort(), false, null));
      assertThrows(IOException.class, rejected::start);
      assertFalse(rejected.isRunning());
    }
  }

  @Test
  void refusedConnectionReportsFailureAndDisconnectedOnlyOnce() throws Exception {
    int port;
    try (ServerSocket reserved = new ServerSocket(0, 1, loopback)) {
      port = reserved.getLocalPort();
    }
    Probe probe = new Probe();
    keep(probe.client);
    assertThrows(
        IOException.class, () -> probe.client.connect(loopback.getHostAddress(), port, "An"));
    assertFalse(probe.client.isConnected());
    assertEquals(1, probe.events.stream().filter(e -> e.kind() == ChatEvent.Kind.ERROR).count());
    assertEquals(
        1, probe.events.stream().filter(e -> e.kind() == ChatEvent.Kind.DISCONNECTED).count());
    probe.client.close();
    assertEquals(
        1, probe.events.stream().filter(e -> e.kind() == ChatEvent.Kind.DISCONNECTED).count());
  }

  @Test
  void nonReadingPeerCannotBlockHealthyClientsMessages() throws Exception {
    ChatServer server = server();
    Probe an = client(server, "An"), binh = client(server, "Bình");
    Socket slow = keep(new Socket());
    slow.setReceiveBufferSize(1024);
    slow.connect(new java.net.InetSocketAddress(loopback, server.port()));
    Protocol.write(
        new DataOutputStream(slow.getOutputStream()), Protocol.frame(Protocol.Type.HELLO, "Slow"));
    assertEquals(
        Protocol.Type.WELCOME, Protocol.read(new DataInputStream(slow.getInputStream())).type());
    // Slow stops reading after the welcome; all healthy messages must still arrive.
    for (int batch = 0; batch < 12; batch++) {
      for (int item = 0; item < 50; item++)
        an.client.send((batch * 50 + item) + ":" + "x".repeat(980));
      final int expected = (batch + 1) * 50;
      await(
          () -> an.messages().size() == expected && binh.messages().size() == expected,
          "healthy delivery while third peer never reads");
    }
    assertEquals(600, binh.messages().size());
    assertTrue(an.client.isConnected());
    assertTrue(binh.client.isConnected());
  }
}
