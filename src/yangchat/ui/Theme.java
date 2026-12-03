package yangchat.ui;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.*;

public final class Theme {
  public static final Color BG = new Color(16, 22, 33),
      PANEL = new Color(24, 33, 48),
      LINE = new Color(46, 60, 79),
      TEXT = new Color(232, 240, 248),
      MUTED = new Color(161, 180, 199),
      ACCENT = new Color(99, 217, 203),
      ERROR = new Color(255, 151, 151);

  private Theme() {}

  public static void install() {
    try {
      UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
    } catch (Exception ignored) {
      /* JDK default remains usable. */
    }
    for (String key :
        new String[] {
          "Label.font",
          "Button.font",
          "TextField.font",
          "TextArea.font",
          "List.font",
          "CheckBox.font",
          "ComboBox.font"
        }) UIManager.put(key, new Font("Dialog", Font.PLAIN, 14));
    UIManager.put("Panel.background", BG);
    UIManager.put("Label.foreground", TEXT);
    UIManager.put("CheckBox.background", BG);
    UIManager.put("CheckBox.foreground", TEXT);
    UIManager.put("OptionPane.background", BG);
    UIManager.put("OptionPane.messageForeground", TEXT);
    UIManager.put("ToolTip.background", PANEL);
    UIManager.put("ToolTip.foreground", TEXT);
  }

  public static JPanel panel(LayoutManager layout) {
    JPanel p = new JPanel(layout);
    p.setBackground(BG);
    return p;
  }

  public static JLabel label(String text) {
    JLabel l = new JLabel(text);
    l.putClientProperty("html.disable", true);
    l.setForeground(TEXT);
    return l;
  }

  public static JTextField input(String text, int columns, String name) {
    JTextField f = new JTextField(text, columns);
    f.setName(name);
    f.setBackground(PANEL);
    f.setForeground(TEXT);
    f.setCaretColor(ACCENT);
    f.setSelectionColor(LINE);
    f.setBorder(new CompoundBorder(new LineBorder(LINE), new EmptyBorder(8, 9, 8, 9)));
    return f;
  }

  public static JButton button(String text, String name, boolean primary) {
    JButton b = new JButton(text);
    b.setName(name);
    b.setFocusPainted(true);
    b.setBackground(primary ? ACCENT : PANEL);
    b.setForeground(primary ? BG : TEXT);
    b.setBorder(
        new CompoundBorder(new LineBorder(primary ? ACCENT : LINE), new EmptyBorder(9, 14, 9, 14)));
    b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    return b;
  }

  public static JTextArea notice() {
    JTextArea a = new JTextArea(2, 20);
    a.setEditable(false);
    a.setLineWrap(true);
    a.setWrapStyleWord(true);
    a.setOpaque(false);
    a.setForeground(ERROR);
    a.setFont(new Font("Dialog", Font.PLAIN, 13));
    return a;
  }

  public static JPanel field(String title, JComponent component) {
    JPanel p = panel(new BorderLayout(0, 5));
    JLabel l = label(title);
    l.setForeground(MUTED);
    l.setLabelFor(component);
    p.add(l, BorderLayout.NORTH);
    p.add(component);
    return p;
  }

  public static JScrollPane scroll(JComponent c) {
    JScrollPane s = new JScrollPane(c);
    s.setBorder(new LineBorder(LINE));
    s.getViewport().setBackground(PANEL);
    return s;
  }
}
