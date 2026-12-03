package yangchat.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.*;
import java.net.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import javax.swing.*;
import org.junit.jupiter.api.*;
import yangchat.net.ChatServer;

/** Actual Swing components + real loopback sockets; no mock server or robot. */
class DesktopFlowTest {
  private final List<ClientFrame> frames = new ArrayList<>();
  private ChatServer server;

  @AfterEach
  void cleanup() throws Exception {
    for (ClientFrame f : frames)
      edt(
          () -> {
            f.dispose();
            return null;
          });
    if (server != null) server.close();
  }

  @Test
  void threeDesktopClientsLeaveRejoinCloseAndRecoverAfterServerRestart() throws Exception {
    Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Needs real Swing desktop or Xvfb");
    server = new ChatServer(InetAddress.getLoopbackAddress(), 0, false, event -> {});
    server.start();
    int port = server.port();
    for (String name : List.of("An", "Binh", "Chi"))
      frames.add(
          edt(
              () -> {
                Theme.install();
                ClientFrame f = new ClientFrame("127.0.0.1", port, name);
                f.setVisible(true);
                f.connectToRoom();
                return f;
              }));
    await(() -> frames.stream().allMatch(f -> members(f) == 3));
    send(frames.get(0), "  Xin chào từ An 🌿\n ");
    await(() -> frames.stream().allMatch(f -> text(f).contains("Xin chào từ An 🌿")));
    await(
        () ->
            ((JTextArea) find(frames.get(0), "client.composer")).getText().isEmpty()
                && button(frames.get(0), "client.send").isEnabled());
    edt(
        () -> {
          button(frames.get(1), "client.leave").doClick();
          return null;
        });
    await(() -> members(frames.get(0)) == 2 && members(frames.get(2)) == 2);
    edt(
        () -> {
          button(frames.get(1), "client.connect").doClick();
          return null;
        });
    await(() -> frames.stream().allMatch(f -> members(f) == 3));
    send(frames.get(1), "Binh đã vào lại phòng");
    await(() -> frames.stream().allMatch(f -> text(f).contains("Binh đã vào lại phòng")));
    ClientFrame old = frames.remove(2);
    edt(
        () -> {
          old.dispose();
          return null;
        });
    await(() -> members(frames.get(0)) == 2);
    frames.add(
        edt(
            () -> {
              ClientFrame f = new ClientFrame("127.0.0.1", port, "Chi");
              f.setVisible(true);
              f.connectToRoom();
              return f;
            }));
    await(() -> frames.stream().allMatch(f -> members(f) == 3));
    edt(
        () -> {
          JTextArea input = (JTextArea) find(frames.get(0), "client.composer");
          input.setText("Bản nháp được giữ khi ngắt kết nối");
          return null;
        });
    server.close();
    await(
        () ->
            frames.stream()
                .allMatch(
                    f ->
                        !button(f, "client.send").isEnabled()
                            && button(f, "client.connect").isEnabled()));
    assertEquals(
        "Bản nháp được giữ khi ngắt kết nối",
        edt(() -> ((JTextArea) find(frames.get(0), "client.composer")).getText()));
    server = new ChatServer(InetAddress.getLoopbackAddress(), port, false, event -> {});
    server.start();
    edt(
        () -> {
          for (ClientFrame f : frames) button(f, "client.connect").doClick();
          return null;
        });
    await(() -> frames.stream().allMatch(f -> members(f) == 3));
    send(frames.get(2), "Server mở lại, Chi gửi tin");
    await(() -> frames.stream().allMatch(f -> text(f).contains("Server mở lại, Chi gửi tin")));
    edt(
        () -> {
          ClientFrame f = frames.get(0);
          f.setSize(620, 510);
          f.validate();
          assertTrue(button(f, "client.connect").getBounds().width > 0);
          JList<?> list = (JList<?>) find(f, "client.members");
          assertTrue(list.getVisibleRect().width >= 100);
          return null;
        });
  }

  @Test
  void connectionFailureAndDraftValidationAppearInsideWindow() throws Exception {
    Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
    int free;
    try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      free = s.getLocalPort();
    }
    ClientFrame f =
        edt(
            () -> {
              Theme.install();
              ClientFrame value = new ClientFrame("127.0.0.1", free, "Demo");
              value.setVisible(true);
              value.connectToRoom();
              return value;
            });
    frames.add(f);
    await(
        () ->
            button(f, "client.connect").isEnabled()
                && !((JTextArea) find(f, "client.error")).getText().isBlank());
    assertFalse(edt(() -> button(f, "client.send").isEnabled()));
  }

  private static void send(ClientFrame f, String message) throws Exception {
    edt(
        () -> {
          ((JTextArea) find(f, "client.composer")).setText(message);
          button(f, "client.send").doClick();
          return null;
        });
  }

  private static int members(ClientFrame f) {
    return ((JList<?>) find(f, "client.members")).getModel().getSize();
  }

  private static String text(ClientFrame f) {
    return ((JTextPane) find(f, "client.transcript")).getText();
  }

  private static JButton button(Container root, String name) {
    return (JButton) find(root, name);
  }

  private static Component find(Container root, String name) {
    for (Component c : root.getComponents()) {
      if (name.equals(c.getName())) return c;
      if (c instanceof Container child) {
        Component found = find(child, name);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static <T> T edt(Callable<T> action) throws Exception {
    if (SwingUtilities.isEventDispatchThread()) return action.call();
    Object[] result = new Object[1];
    Throwable[] failure = new Throwable[1];
    SwingUtilities.invokeAndWait(
        () -> {
          try {
            result[0] = action.call();
          } catch (Throwable e) {
            failure[0] = e;
          }
        });
    if (failure[0] != null) throw new AssertionError(failure[0]);
    @SuppressWarnings("unchecked")
    T value = (T) result[0];
    return value;
  }

  private static void await(Callable<Boolean> condition) throws Exception {
    long until = System.nanoTime() + 10_000_000_000L;
    while (System.nanoTime() < until) {
      if (edt(condition)) return;
      Thread.sleep(25);
    }
    fail("Timed out waiting for actual TCP/Swing state");
  }
}
