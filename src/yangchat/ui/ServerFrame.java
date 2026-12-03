package yangchat.ui;

import java.awt.*;
import java.awt.event.*;
import java.net.*;
import java.util.concurrent.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import yangchat.net.*;

public final class ServerFrame extends JFrame {
  private final JTextField port;
  private final JCheckBox lan = new JCheckBox("Cho phép LAN (không TLS / tài khoản)");
  private final JButton start = Theme.button("Mở phòng", "server.start", true),
      stop = Theme.button("Dừng server", "server.stop", false);
  private final JLabel status = Theme.label("Server chưa chạy"),
      count = Theme.label("0 / 16 thành viên");
  private final JTextArea error = Theme.notice(), log = new JTextArea();
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(
          r -> {
            Thread t = new Thread(r, "yangchat-server-start");
            t.setDaemon(true);
            return t;
          });
  private ChatServer server;
  private long generation;

  public ServerFrame(int initialPort, boolean allowLan) {
    super("YangChat · Server");
    setDefaultCloseOperation(DISPOSE_ON_CLOSE);
    setSize(700, 510);
    setMinimumSize(new Dimension(580, 420));
    setLocationByPlatform(true);
    port = Theme.input(Integer.toString(initialPort), 6, "server.port");
    lan.setSelected(allowLan);
    lan.setName("server.lan");
    JPanel root = Theme.panel(new BorderLayout(0, 13));
    root.setBorder(new EmptyBorder(18, 20, 18, 20));
    setContentPane(root);
    JLabel title = Theme.label("YANGCHAT  /  MÁY CHỦ PHÒNG");
    title.setFont(new Font("Dialog", Font.BOLD, 20));
    JPanel header = Theme.panel(new BorderLayout(0, 9));
    header.add(title, BorderLayout.NORTH);
    header.add(status);
    header.add(count, BorderLayout.SOUTH);
    JPanel control = Theme.panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    control.add(Theme.field("Cổng TCP", port));
    control.add(start);
    control.add(stop);
    JPanel top = Theme.panel(new BorderLayout(0, 13));
    top.add(header, BorderLayout.NORTH);
    top.add(control);
    top.add(lan, BorderLayout.SOUTH);
    root.add(top, BorderLayout.NORTH);
    log.setName("server.log");
    log.setEditable(false);
    log.setLineWrap(true);
    log.setWrapStyleWord(true);
    log.setFont(new Font("Monospaced", Font.PLAIN, 13));
    log.setForeground(Theme.TEXT);
    log.setBackground(Theme.PANEL);
    log.setBorder(new EmptyBorder(10, 10, 10, 10));
    root.add(Theme.scroll(log));
    error.setName("server.error");
    status.setName("server.status");
    JPanel footer = Theme.panel(new BorderLayout(0, 5));
    footer.add(error, BorderLayout.NORTH);
    JTextArea help = Theme.notice();
    help.setForeground(Theme.MUTED);
    help.setText(
        "Mặc định: chỉ cùng máy (127.0.0.1). LAN cần bật rõ ràng và chỉ dùng mạng nội bộ tin cậy."
            + " Không mở port/router ra Internet.");
    footer.add(help);
    root.add(footer, BorderLayout.SOUTH);
    stop.setEnabled(false);
    start.setMnemonic(KeyEvent.VK_M);
    stop.setMnemonic(KeyEvent.VK_D);
    start.addActionListener(e -> startRoom());
    stop.addActionListener(e -> stopRoom());
    port.addActionListener(e -> startRoom());
    addWindowListener(
        new WindowAdapter() {
          public void windowClosed(WindowEvent e) {
            stopRoom();
            worker.shutdownNow();
          }
        });
    line("Sẵn sàng. Mở server, sau đó mở các client dùng cùng cổng.");
  }

  public void startRoom() {
    if (server != null || !start.isEnabled()) return;
    final int targetPort;
    try {
      targetPort = Integer.parseInt(port.getText().trim());
      if (targetPort < 0 || targetPort > 65535) throw new NumberFormatException();
    } catch (NumberFormatException e) {
      error.setText("Cổng phải từ 1–65535 (0: chọn cổng trống để thử).");
      return;
    }
    final long attempt = ++generation;
    boolean allowLan = lan.isSelected();
    start.setEnabled(false);
    port.setEnabled(false);
    lan.setEnabled(false);
    error.setText("");
    status.setText("Đang mở phòng…");
    worker.execute(
        () -> {
          ChatServer candidate = null;
          try {
            candidate =
                new ChatServer(
                    InetAddress.getByName(allowLan ? "0.0.0.0" : "127.0.0.1"),
                    targetPort,
                    allowLan,
                    event ->
                        SwingUtilities.invokeLater(
                            () -> {
                              if (generation == attempt && isDisplayable()) handle(event);
                            }));
            candidate.start();
            final ChatServer ready = candidate;
            SwingUtilities.invokeLater(
                () -> {
                  if (generation != attempt || !isDisplayable()) {
                    ready.close();
                    return;
                  }
                  server = ready;
                  port.setText(Integer.toString(ready.port()));
                  stop.setEnabled(true);
                  status.setText(
                      "Đang chạy · " + (allowLan ? "0.0.0.0" : "127.0.0.1") + ":" + ready.port());
                  status.setForeground(Theme.ACCENT);
                  line("Phòng đã mở. Tối đa 16 client; dữ liệu chỉ trong bộ nhớ.");
                });
          } catch (Exception ex) {
            if (candidate != null) candidate.close();
            SwingUtilities.invokeLater(
                () -> {
                  if (generation != attempt || !isDisplayable()) return;
                  idle();
                  error.setText(
                      "Không mở được server: "
                          + (ex.getMessage() == null ? "hãy kiểm tra cổng." : ex.getMessage()));
                });
          }
        });
  }

  public void stopRoom() {
    generation++;
    ChatServer old = server;
    server = null;
    if (old != null) {
      old.close();
      line("Đã dừng server và đóng các kết nối. Có thể mở lại cùng cổng.");
    }
    idle();
  }

  private void idle() {
    start.setEnabled(true);
    stop.setEnabled(false);
    port.setEnabled(true);
    lan.setEnabled(true);
    status.setText("Server đã dừng / chưa chạy");
    status.setForeground(Theme.MUTED);
    count.setText("0 / 16 thành viên");
  }

  private void handle(ChatEvent e) {
    if (e.kind() == ChatEvent.Kind.MEMBERS) count.setText(e.members().size() + " / 16 thành viên");
    if (e.kind() == ChatEvent.Kind.INFO
        || e.kind() == ChatEvent.Kind.ERROR
        || e.kind() == ChatEvent.Kind.CONNECTED
        || e.kind() == ChatEvent.Kind.DISCONNECTED) line(e.text());
  }

  private void line(String text) {
    if (log.getDocument().getLength() > 60000) log.setText("Nhật ký cũ đã rút gọn.\n");
    log.append(text + "\n");
    log.setCaretPosition(log.getDocument().getLength());
  }
}
