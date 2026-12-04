package yangchat.ui;

import java.awt.*;
import java.awt.event.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.*;
import yangchat.net.*;

/** Swing is touched only on the EDT. Each connection attempt gets a new transport. */
public final class ClientFrame extends JFrame {
  private final JTextField host, port, nickname;
  private final JButton connect = Theme.button("Kết nối", "client.connect", true),
      leave = Theme.button("Rời phòng", "client.leave", false),
      saveTranscript = Theme.button("Lưu hội thoại", "client.saveTranscript", false),
      send = Theme.button("Gửi", "client.send", true);
  private final JLabel status = Theme.label("Chưa kết nối"),
      memberCount = Theme.label("Thành viên · 0");
  private final JTextArea error = Theme.notice(), composer = new JTextArea(3, 24);
  private final JTextPane transcript = new JTextPane();
  private final DefaultListModel<String> people = new DefaultListModel<>();
  private final ExecutorService connector =
      Executors.newSingleThreadExecutor(
          r -> {
            Thread t = new Thread(r, "yangchat-ui-connect");
            t.setDaemon(true);
            return t;
          });
  private ChatClient transport;
  private long generation;
  private boolean connected, connecting;
  private String activeName = "", pending, pendingDraft;
  private Timer receiptTimer;
  private static final DateTimeFormatter CLOCK =
      DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

  public ClientFrame(String initialHost, int initialPort, String initialName) {
    super("YangChat · Client" + (initialName.isBlank() ? "" : " · " + initialName));
    host = Theme.input(initialHost, 12, "client.host");
    port = Theme.input(Integer.toString(initialPort), 5, "client.port");
    nickname = Theme.input(initialName, 10, "client.nickname");
    setDefaultCloseOperation(DISPOSE_ON_CLOSE);
    setMinimumSize(new Dimension(590, 450));
    setSize(930, 650);
    setLocationByPlatform(true);
    JPanel root = Theme.panel(new BorderLayout(0, 12));
    root.setBorder(new EmptyBorder(16, 18, 14, 18));
    setContentPane(root);
    JLabel brand = Theme.label("YANGCHAT  /  PHÒNG CHUNG");
    brand.setFont(new Font("Dialog", Font.BOLD, 20));
    JPanel heading = Theme.panel(new BorderLayout());
    heading.add(brand);
    heading.add(status, BorderLayout.SOUTH);
    JPanel fields = Theme.panel(new GridBagLayout());
    GridBagConstraints g = new GridBagConstraints();
    g.gridy = 0;
    g.fill = GridBagConstraints.HORIZONTAL;
    g.insets = new Insets(0, 0, 0, 8);
    g.gridx = 0;
    g.weightx = 1;
    fields.add(Theme.field("Máy chủ", host), g);
    g.gridx = 1;
    g.weightx = 0;
    fields.add(Theme.field("Cổng", port), g);
    g.gridx = 2;
    g.weightx = 1;
    g.insets = new Insets(0, 0, 0, 0);
    fields.add(Theme.field("Tên của bạn", nickname), g);
    JPanel actions = Theme.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
    actions.add(connect);
    actions.add(leave);
    actions.add(saveTranscript);
    g.gridx = 0;
    g.gridy = 1;
    g.gridwidth = 3;
    g.weightx = 1;
    g.insets = new Insets(9, 0, 0, 0);
    fields.add(actions, g);
    JPanel top = Theme.panel(new BorderLayout(0, 13));
    top.add(heading, BorderLayout.NORTH);
    top.add(fields);
    root.add(top, BorderLayout.NORTH);
    transcript.setName("client.transcript");
    transcript.setEditable(false);
    transcript.setBackground(Theme.PANEL);
    transcript.setForeground(Theme.TEXT);
    transcript.setFont(new Font("Dialog", Font.PLAIN, 15));
    transcript.setBorder(new EmptyBorder(10, 12, 10, 12));
    transcript.getAccessibleContext().setAccessibleName("Cuộc trò chuyện");
    JList<String> list = new JList<>(people);
    list.setName("client.members");
    list.setBackground(Theme.PANEL);
    list.setForeground(Theme.TEXT);
    list.setFixedCellHeight(31);
    list.setBorder(new EmptyBorder(6, 9, 6, 9));
    list.getAccessibleContext().setAccessibleName("Danh sách thành viên");
    JPanel members = Theme.panel(new BorderLayout(0, 8));
    members.add(memberCount, BorderLayout.NORTH);
    members.add(Theme.scroll(list));
    members.setMinimumSize(new Dimension(120, 100));
    JSplitPane room =
        new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, Theme.scroll(transcript), members);
    room.setResizeWeight(.81);
    room.setDividerLocation(680);
    room.setBorder(null);
    room.setBackground(Theme.BG);
    room.setContinuousLayout(true);
    root.add(room);
    composer.setName("client.composer");
    composer.setLineWrap(true);
    composer.setWrapStyleWord(true);
    composer.setBackground(Theme.PANEL);
    composer.setForeground(Theme.TEXT);
    composer.setCaretColor(Theme.ACCENT);
    composer.setFont(new Font("Dialog", Font.PLAIN, 15));
    composer.setBorder(new EmptyBorder(9, 10, 9, 10));
    composer.getAccessibleContext().setAccessibleName("Tin nhắn");
    JPanel writing = Theme.panel(new BorderLayout(9, 0));
    writing.add(Theme.scroll(composer));
    writing.add(send, BorderLayout.EAST);
    JLabel hint =
        Theme.label("Enter gửi · Shift+Enter xuống dòng · Ctrl+L nhập tin · Tối đa 1.000 ký tự");
    hint.setForeground(Theme.MUTED);
    hint.setFont(new Font("Dialog", Font.PLAIN, 12));
    error.setName("client.error");
    status.setName("client.status");
    JPanel bottom = Theme.panel(new BorderLayout(0, 6));
    bottom.add(error, BorderLayout.NORTH);
    bottom.add(writing);
    bottom.add(hint, BorderLayout.SOUTH);
    root.add(bottom, BorderLayout.SOUTH);
    connect.setMnemonic(KeyEvent.VK_K);
    leave.setMnemonic(KeyEvent.VK_R);
    send.setMnemonic(KeyEvent.VK_G);
    connect.addActionListener(e -> connectToRoom());
    leave.addActionListener(e -> disconnect());
    send.addActionListener(e -> sendMessage());
    saveTranscript.addActionListener(e -> exportTranscript());
    nickname.addActionListener(e -> connectToRoom());
    composer.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "send");
    composer
        .getActionMap()
        .put(
            "send",
            new AbstractAction() {
              public void actionPerformed(ActionEvent e) {
                sendMessage();
              }
            });
    composer
        .getInputMap()
        .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), "insert-break");
    root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
        .put(KeyStroke.getKeyStroke(KeyEvent.VK_L, InputEvent.CTRL_DOWN_MASK), "compose");
    root.getActionMap()
        .put(
            "compose",
            new AbstractAction() {
              public void actionPerformed(ActionEvent e) {
                if (connected) composer.requestFocusInWindow();
              }
            });
    addWindowListener(
        new WindowAdapter() {
          public void windowClosed(WindowEvent e) {
            disconnect();
            connector.shutdownNow();
          }
        });
    setConnectionState(false, false, "Chưa kết nối · chỉ lưu hội thoại trong phiên này");
    append(
        "YANGCHAT",
        "Mở server trước, nhập tên rồi kết nối. Không có tài khoản, mã hóa TLS hoặc lịch sử trên"
            + " đĩa.",
        Theme.MUTED);
  }

  private void exportTranscript() {
    JFileChooser chooser = new JFileChooser();
    chooser.setDialogTitle("Lưu nội dung đang hiển thị (UTF-8, không mã hóa)");
    chooser.setSelectedFile(new java.io.File("yangchat-transcript.txt"));
    if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
    java.nio.file.Path destination = chooser.getSelectedFile().toPath();
    String snapshot = transcript.getText();
    saveTranscript.setEnabled(false);
    new SwingWorker<Void, Void>() {
      @Override
      protected Void doInBackground() throws Exception {
        TranscriptExport.writeNew(destination, snapshot);
        return null;
      }

      @Override
      protected void done() {
        saveTranscript.setEnabled(true);
        if (!isDisplayable()) return;
        try {
          get();
          JOptionPane.showMessageDialog(
              ClientFrame.this, "Đã lưu nội dung hội thoại hiện tại.", "YangChat",
              JOptionPane.INFORMATION_MESSAGE);
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
        } catch (ExecutionException failure) {
          JOptionPane.showMessageDialog(
              ClientFrame.this,
              "Không lưu được. Hãy chọn tên tệp mới và kiểm tra quyền ghi.",
              "YangChat", JOptionPane.ERROR_MESSAGE);
        }
      }
    }.execute();
  }

  public void connectToRoom() {
    if (connected || connecting) return;
    final int targetPort;
    try {
      targetPort = Integer.parseInt(port.getText().trim());
      if (targetPort < 1 || targetPort > 65535) throw new NumberFormatException();
    } catch (NumberFormatException e) {
      error.setText("Cổng phải từ 1 đến 65535.");
      port.requestFocusInWindow();
      return;
    }
    if (host.getText().trim().isEmpty() || nickname.getText().trim().isEmpty()) {
      error.setText("Nhập máy chủ và tên của bạn trước khi kết nối.");
      nickname.requestFocusInWindow();
      return;
    }
    final long attempt = ++generation;
    activeName = nickname.getText().trim();
    error.setText("");
    ChatClient next =
        new ChatClient(
            event ->
                SwingUtilities.invokeLater(
                    () -> {
                      if (generation == attempt && isDisplayable()) handle(event);
                    }));
    transport = next;
    setConnectionState(
        false, true, "Đang kết nối tới " + host.getText().trim() + ":" + targetPort + "…");
    final String address = host.getText().trim(), name = activeName;
    connector.execute(
        () -> {
          try {
            next.connect(address, targetPort, name);
          } catch (Exception ex) {
            SwingUtilities.invokeLater(
                () -> {
                  if (generation != attempt || !isDisplayable()) return;
                  next.close();
                  setConnectionState(false, false, "Kết nối không thành công");
                  error.setText(safe(ex) + " Bạn có thể sửa địa chỉ/tên và kết nối lại.");
                });
          }
        });
  }

  public void disconnect() {
    generation++;
    if (receiptTimer != null) receiptTimer.stop();
    pending = null;
    ChatClient old = transport;
    transport = null;
    if (old != null) old.close();
    boolean wasActive = connected || connecting;
    setConnectionState(false, false, "Đã rời phòng · có thể kết nối lại");
    people.clear();
    memberCount.setText("Thành viên · 0");
    if (wasActive)
      append(
          "HỆ THỐNG",
          "Bạn đã rời phòng. Hội thoại và bản nháp trong cửa sổ này được giữ.",
          Theme.MUTED);
  }

  private void handle(ChatEvent event) {
    switch (event.kind()) {
      case CONNECTED -> {
        if (!event.sender().isBlank()) activeName = event.sender();
        setTitle("YangChat · Client · " + activeName);
        setConnectionState(true, false, "Đã kết nối · " + host.getText() + ":" + port.getText());
        error.setText("");
        composer.requestFocusInWindow();
      }
      case DISCONNECTED -> {
        if (receiptTimer != null) receiptTimer.stop();
        pending = null;
        setConnectionState(false, false, "Mất kết nối · bấm Kết nối để vào lại");
        people.clear();
        memberCount.setText("Thành viên · 0");
        error.setText(
            "Kết nối đã đóng. Tin chưa xuất hiện trong hội thoại có thể chưa đến server; ứng dụng"
                + " không tự gửi lại.");
        append("HỆ THỐNG", event.text(), Theme.ERROR);
      }
      case MEMBERS -> {
        people.clear();
        event.members().forEach(people::addElement);
        memberCount.setText("Thành viên · " + people.size());
      }
      case MESSAGE -> {
        append(
            CLOCK.format(event.time()) + "  " + event.sender(),
            event.text(),
            event.sender().equals(activeName) ? Theme.ACCENT : Theme.TEXT);
        if (event.sender().equals(activeName) && event.text().equals(pending)) {
          if (receiptTimer != null) receiptTimer.stop();
          if (composer.getText().equals(pendingDraft)) composer.setText("");
          pending = null;
          pendingDraft = null;
          send.setEnabled(connected);
        }
      }
      case ERROR -> error.setText(event.text());
      case INFO -> append("HỆ THỐNG", event.text(), Theme.MUTED);
    }
  }

  private void sendMessage() {
    if (!connected || transport == null || pending != null) return;
    String draft = composer.getText(),
        message = draft.replace("\r\n", "\n").replace('\r', '\n').strip();
    if (message.isBlank()) {
      error.setText("Tin nhắn đang trống.");
      composer.requestFocusInWindow();
      return;
    }
    if (message.length() > ChatClient.MAX_MESSAGE_LENGTH) {
      error.setText("Tin nhắn vượt quá 1.000 ký tự. Bản nháp được giữ để sửa.");
      return;
    }
    try {
      transport.send(message);
      pending = message;
      pendingDraft = draft;
      send.setEnabled(false);
      error.setText("");
      receiptTimer =
          new Timer(
              5000,
              e -> {
                pending = null;
                send.setEnabled(connected);
                error.setText(
                    "Chưa nhận echo từ server. Bản nháp được giữ; kiểm tra hội thoại trước khi gửi"
                        + " lại.");
              });
      receiptTimer.setRepeats(false);
      receiptTimer.start();
    } catch (Exception e) {
      error.setText(safe(e) + " Bản nháp được giữ.");
    }
  }

  private void setConnectionState(boolean online, boolean busy, String text) {
    connected = online;
    connecting = busy;
    status.setText(text);
    status.setForeground(online ? Theme.ACCENT : Theme.MUTED);
    connect.setEnabled(!online && !busy);
    leave.setEnabled(online || busy);
    send.setEnabled(online && pending == null);
    composer.setEnabled(online);
    host.setEnabled(!online && !busy);
    port.setEnabled(!online && !busy);
    nickname.setEnabled(!online && !busy);
  }

  private void append(String heading, String text, Color color) {
    StyledDocument doc = transcript.getStyledDocument();
    SimpleAttributeSet nameStyle = new SimpleAttributeSet();
    StyleConstants.setForeground(nameStyle, color);
    StyleConstants.setBold(nameStyle, true);
    SimpleAttributeSet bodyStyle = new SimpleAttributeSet();
    StyleConstants.setForeground(bodyStyle, Theme.TEXT);
    StyleConstants.setFontSize(bodyStyle, 15);
    try {
      if (doc.getLength() > 200000) doc.remove(0, doc.getLength() - 150000);
      doc.insertString(doc.getLength(), heading + "\n", nameStyle);
      doc.insertString(doc.getLength(), text + "\n\n", bodyStyle);
      transcript.setCaretPosition(doc.getLength());
    } catch (BadLocationException e) {
      error.setText("Chưa hiển thị được tin nhắn.");
    }
  }

  private static String safe(Exception e) {
    return e.getMessage() == null ? "Không kết nối được máy chủ." : e.getMessage();
  }
}
