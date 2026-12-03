package yangchat;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import yangchat.ui.*;

/** Runnable desktop entry point. No socket is opened until a role is started. */
public final class YangChat {
  private YangChat() {}

  public static void main(String[] args) {
    String role = "launcher", host = "127.0.0.1", name = "";
    int port = 1201;
    boolean start = false, connect = false, lan = false;
    try {
      for (int i = 0; i < args.length; i++)
        switch (args[i]) {
          case "--server" -> role = "server";
          case "--client" -> role = "client";
          case "--host" -> host = args[++i];
          case "--port" -> {
            port = Integer.parseInt(args[++i]);
            if (port < 0 || port > 65535) throw new IllegalArgumentException();
          }
          case "--name" -> name = args[++i];
          case "--start" -> start = true;
          case "--connect" -> connect = true;
          case "--lan" -> lan = true;
          case "--help" -> {
            usage();
            return;
          }
          default -> throw new IllegalArgumentException();
        }
    } catch (Exception e) {
      System.err.println("Tham số không hợp lệ.");
      usage();
      return;
    }
    if (GraphicsEnvironment.isHeadless()) {
      System.err.println(
          "YangChat cần môi trường desktop. Để kiểm thử TCP không giao diện, chạy mvn test.");
      return;
    }
    final String selectedRole = role, address = host, nickname = name;
    final int tcpPort = port;
    final boolean autoStart = start, autoConnect = connect, allowLan = lan;
    SwingUtilities.invokeLater(
        () -> {
          Theme.install();
          if (selectedRole.equals("server")) {
            ServerFrame frame = new ServerFrame(tcpPort, allowLan);
            frame.setVisible(true);
            if (autoStart) frame.startRoom();
          } else if (selectedRole.equals("client")) {
            ClientFrame frame = new ClientFrame(address, tcpPort, nickname);
            frame.setVisible(true);
            if (autoConnect) frame.connectToRoom();
          } else launcher();
        });
  }

  private static void launcher() {
    JFrame f = new JFrame("YangChat · Bắt đầu");
    f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    f.setMinimumSize(new Dimension(540, 370));
    f.setSize(580, 390);
    f.setLocationByPlatform(true);
    JPanel p = Theme.panel(new BorderLayout(0, 20));
    p.setBorder(new EmptyBorder(27, 30, 27, 30));
    f.setContentPane(p);
    JLabel brand = Theme.label("YANGCHAT");
    brand.setFont(new Font("Dialog", Font.BOLD, 30));
    p.add(brand, BorderLayout.NORTH);
    JTextArea intro = Theme.notice();
    intro.setFont(new Font("Dialog", Font.PLAIN, 16));
    intro.setForeground(Theme.TEXT);
    intro.setText(
        "Một phòng nhỏ. Nhiều cuộc trò chuyện.\n\n"
            + "1. Mở máy chủ và bấm Mở phòng.\n"
            + "2. Mở các client, nhập tên khác nhau và kết nối.\n\n"
            + "Mặc định cùng máy: 127.0.0.1:1201. Không tài khoản, TLS hoặc lưu tin trên đĩa.");
    p.add(intro);
    JPanel buttons = Theme.panel(new GridLayout(1, 2, 12, 0));
    JButton server = Theme.button("Mở máy chủ", "launcher.server", true),
        client = Theme.button("Mở client", "launcher.client", false);
    buttons.add(server);
    buttons.add(client);
    p.add(buttons, BorderLayout.SOUTH);
    server.addActionListener(
        e -> {
          ServerFrame s = new ServerFrame(1201, false);
          s.setVisible(true);
        });
    client.addActionListener(
        e -> {
          ClientFrame c = new ClientFrame("127.0.0.1", 1201, "");
          c.setVisible(true);
        });
    f.setVisible(true);
  }

  private static void usage() {
    System.out.println(
        "YangChat (Java 17+)\n"
            + "  java -jar YangChat.jar\n"
            + "  java -jar YangChat.jar --server [--start] [--port 1201] [--lan]\n"
            + "  java -jar YangChat.jar --client [--host 127.0.0.1] [--port 1201] [--name An]"
            + " [--connect]\n"
            + "LAN: plaintext, no authentication; trusted local networks only.");
  }
}
