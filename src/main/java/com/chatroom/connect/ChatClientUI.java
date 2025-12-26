package com.chatroom.connect;

import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.*;
import java.net.*;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

public class ChatClientUI extends JFrame {
    // 网络相关（复用原有逻辑）
    private Socket tcpSocket;
    private InputStream inputStream;
    private BufferedReader in;
    private PrintWriter out;
    private DatagramSocket udpSocket;
    private String userName;
    private String serverIp;

    // UI组件
    private JTextArea msgTextArea; // 消息显示区
    private JTextField msgInputField; // 文本输入框
    private JList<String> onlineUserList; // 在线用户列表
    private DefaultListModel<String> userListModel; // 用户列表数据模型
    private JButton sendTextBtn; // 发送文本按钮
    private JButton sendVoiceBtn; // 发送语音消息按钮
    private JButton startCallBtn; // 开始通话按钮
    private JButton stopCallBtn; // 结束通话按钮
    private JLabel statusLabel; // 状态提示标签（录制/通话中）

    // 通话相关标记：改用AtomicBoolean保证线程安全+有效final
    private AtomicBoolean isCalling = new AtomicBoolean(false);
    private Thread captureThread; // 语音采集线程
    private Thread playThread; // 语音播放线程

    // 构造方法：初始化UI+连接服务端
    public ChatClientUI(String serverIp, String userName) {
        this.serverIp = serverIp;
        this.userName = userName;
        initNetwork(); // 初始化网络连接
        initUI(); // 初始化UI
        startReceiveMessageThread(); // 启动消息接收线程
    }

    // 初始化网络连接（复用原有逻辑）
    private void initNetwork() {
        try {
            tcpSocket = new Socket(serverIp, CommonConstants.TCP_PORT);
            udpSocket = new DatagramSocket();
            inputStream = tcpSocket.getInputStream();
            in = new BufferedReader(new InputStreamReader(inputStream));
            out = new PrintWriter(tcpSocket.getOutputStream(), true);
            out.println(userName); // 发送用户名到服务端
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "连接服务端失败：" + e.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }

    // 初始化UI（核心：打造美观有辨识度的界面）
    private void initUI() {
        // 窗口基础设置
        setTitle("LanChat - " + userName);
        setSize(800, 600);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null); // 居中显示
        setResizable(true);

        // 全局样式：字体、颜色
        Font mainFont = new Font("微软雅黑", Font.PLAIN, 14);
        Color primaryColor = new Color(30, 144, 255); // 深蓝色主色调
        Color bgColor = new Color(245, 245, 245); // 浅灰背景
        Color accentColor = new Color(0, 191, 255); // 亮蓝色强调色

        // 主面板：侧边栏（用户列表）+ 右侧（消息+功能区）
        JPanel mainPanel = new JPanel(new BorderLayout(10, 10));
        mainPanel.setBorder(new EmptyBorder(10, 10, 10, 10));
        mainPanel.setBackground(bgColor);

        // -------------------- 侧边栏：在线用户列表 --------------------
        JPanel sidePanel = new JPanel(new BorderLayout(5, 5));
        sidePanel.setPreferredSize(new Dimension(180, 0));
        sidePanel.setBackground(Color.WHITE);
        sidePanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(primaryColor, 1),
                new EmptyBorder(8, 8, 8, 8)
        ));

        JLabel userListTitle = new JLabel("在线用户");
        userListTitle.setFont(new Font("微软雅黑", Font.BOLD, 16));
        userListTitle.setForeground(primaryColor);
        sidePanel.add(userListTitle, BorderLayout.NORTH);

        userListModel = new DefaultListModel<>();
        onlineUserList = new JList<>(userListModel);
        onlineUserList.setFont(mainFont);
        onlineUserList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        onlineUserList.setBackground(bgColor);
        JScrollPane userListScroll = new JScrollPane(onlineUserList);
        userListScroll.setBorder(null);
        sidePanel.add(userListScroll, BorderLayout.CENTER);

        mainPanel.add(sidePanel, BorderLayout.WEST);

        // -------------------- 右侧：消息+功能区 --------------------
        JPanel rightPanel = new JPanel(new BorderLayout(10, 10));
        rightPanel.setBackground(bgColor);

        // 消息显示区
        msgTextArea = new JTextArea();
        msgTextArea.setFont(mainFont);
        msgTextArea.setEditable(false);
        msgTextArea.setLineWrap(true);
        msgTextArea.setWrapStyleWord(true);
        msgTextArea.setBackground(Color.WHITE);
        msgTextArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(primaryColor, 1),
                new EmptyBorder(8, 8, 8, 8)
        ));
        JScrollPane msgScroll = new JScrollPane(msgTextArea);
        rightPanel.add(msgScroll, BorderLayout.CENTER);

        // 功能区：输入框+按钮
        JPanel funcPanel = new JPanel(new BorderLayout(8, 8));
        funcPanel.setBackground(bgColor);

        // 文本输入框
        msgInputField = new JTextField();
        msgInputField.setFont(mainFont);
        msgInputField.setBorder(BorderFactory.createLineBorder(Color.LIGHT_GRAY, 1));
        funcPanel.add(msgInputField, BorderLayout.CENTER);

        // 按钮面板
        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnPanel.setBackground(bgColor);

        // 发送文本按钮
        sendTextBtn = createStyledButton("发送文本", primaryColor, Color.WHITE);
        btnPanel.add(sendTextBtn);

        // 发送语音消息按钮
        sendVoiceBtn = createStyledButton("发送语音消息", new Color(60, 179, 113), Color.WHITE);
        btnPanel.add(sendVoiceBtn);

        // 通话按钮组
        startCallBtn = createStyledButton("开始通话", new Color(255, 140, 0), Color.WHITE);
        stopCallBtn = createStyledButton("结束通话", new Color(220, 20, 60), Color.WHITE);
        stopCallBtn.setEnabled(false);
        btnPanel.add(startCallBtn);
        btnPanel.add(stopCallBtn);

        funcPanel.add(btnPanel, BorderLayout.EAST);

        // 状态提示标签
        statusLabel = new JLabel("就绪");
        statusLabel.setFont(mainFont);
        statusLabel.setForeground(primaryColor);
        statusLabel.setBorder(new EmptyBorder(5, 0, 0, 0));
        funcPanel.add(statusLabel, BorderLayout.SOUTH);

        rightPanel.add(funcPanel, BorderLayout.SOUTH);
        mainPanel.add(rightPanel, BorderLayout.CENTER);

        // 绑定窗口
        add(mainPanel);

        // -------------------- 按钮事件绑定 --------------------
        // 发送文本消息
        sendTextBtn.addActionListener(e -> {
            String msg = msgInputField.getText().trim();
            if (!msg.isEmpty()) {
                out.println(msg);
                msgTextArea.append("我：" + msg + "\n");
                msgInputField.setText("");
            }
        });

        // 发送语音消息：修复lambda变量final问题
        sendVoiceBtn.addActionListener(e -> {
            final String targetUser = getSelectedUser(); // 声明为final
            if (targetUser == null) {
                JOptionPane.showMessageDialog(this, "请先选择接收语音消息的用户！", "提示", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            new Thread(() -> {
                try {
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("正在录制语音（3秒）...");
                        sendVoiceBtn.setEnabled(false);
                    });
                    // 录制3秒语音
                    byte[] audioData = AudioUtils.captureAudio(3);
                    // 发送语音消息指令
                    out.println("VOICE:" + targetUser + ":" + audioData.length);
                    // 发送语音数据
                    OutputStream os = tcpSocket.getOutputStream();
                    os.write(audioData);
                    os.flush();
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("语音消息发送成功！");
                        msgTextArea.append("我：发送语音消息给 " + targetUser + "\n");
                    });
                } catch (IOException | LineUnavailableException ex) {
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("语音录制失败");
                        JOptionPane.showMessageDialog(this, "语音录制失败：" + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                    });
                } finally {
                    SwingUtilities.invokeLater(() -> {
                        sendVoiceBtn.setEnabled(true);
                    });
                    // 3秒后重置状态
                    new Thread(() -> {
                        try {
                            Thread.sleep(3000);
                            SwingUtilities.invokeLater(() -> {
                                statusLabel.setText("就绪");
                            });
                        } catch (InterruptedException ex) {
                            ex.printStackTrace();
                        }
                    }).start();
                }
            }).start();
        });

        // 开始实时通话：修复lambda变量final问题
        startCallBtn.addActionListener(e -> {
            final String targetUser = getSelectedUser(); // 声明为final
            if (targetUser == null) {
                JOptionPane.showMessageDialog(this, "请先选择通话对象！", "提示", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            if (isCalling.get()) return;

            isCalling.set(true);
            SwingUtilities.invokeLater(() -> {
                startCallBtn.setEnabled(false);
                stopCallBtn.setEnabled(true);
                statusLabel.setText("通话中（与" + targetUser + "），点击结束通话退出");
                msgTextArea.append("我：开始与 " + targetUser + " 实时通话\n");
            });

            // 启动语音采集线程（UDP发送）
            captureThread = new Thread(() -> {
                try {
                    AudioFormat format = AudioUtils.getAudioFormat();
                    TargetDataLine captureLine = (TargetDataLine) AudioSystem.getLine(
                            new DataLine.Info(TargetDataLine.class, format)
                    );
                    captureLine.open(format);
                    captureLine.start();

                    byte[] buffer = new byte[CommonConstants.BUFFER_SIZE];
                    InetAddress serverAddr = InetAddress.getByName(serverIp);

                    while (isCalling.get()) { // 使用AtomicBoolean的get()方法
                        int bytesRead = captureLine.read(buffer, 16, buffer.length - 16);
                        if (bytesRead > 0) {
                            // 前16字节填充目标用户名
                            byte[] nameBytes = targetUser.getBytes();
                            System.arraycopy(nameBytes, 0, buffer, 0, Math.min(nameBytes.length, 16));
                            DatagramPacket packet = new DatagramPacket(
                                    buffer, 16 + bytesRead, serverAddr, CommonConstants.UDP_PORT
                            );
                            udpSocket.send(packet);
                        }
                    }

                    captureLine.stop();
                    captureLine.close();
                } catch (Exception ex) {
                    if (isCalling.get()) { // 非主动结束的异常
                        SwingUtilities.invokeLater(() -> {
                            JOptionPane.showMessageDialog(this, "通话异常：" + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                            stopCall();
                        });
                    }
                }
            });
            captureThread.start();

            // 启动语音播放线程（UDP接收）
            playThread = new Thread(() -> {
                try {
                    byte[] buffer = new byte[CommonConstants.BUFFER_SIZE];
                    while (isCalling.get()) { // 使用AtomicBoolean的get()方法
                        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                        udpSocket.receive(packet);
                        AudioUtils.playAudio(buffer);
                    }
                } catch (Exception ex) {
                    if (isCalling.get()) {
                        SwingUtilities.invokeLater(this::stopCall);
                    }
                }
            });
            playThread.start();
        });

        // 结束通话
        stopCallBtn.addActionListener(e -> stopCall());

        // 文本输入框按回车发送
        msgInputField.addActionListener(e -> sendTextBtn.doClick());
    }

    // 创建样式统一的按钮（圆角、hover效果）
    private JButton createStyledButton(String text, Color bgColor, Color fgColor) {
        JButton btn = new JButton(text);
        btn.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        btn.setBackground(bgColor);
        btn.setForeground(fgColor);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setBorder(new EmptyBorder(8, 16, 8, 16));
        // 圆角效果
        btn.setUI(new javax.swing.plaf.basic.BasicButtonUI() {
            @Override
            public void paint(Graphics g, JComponent c) {
                Graphics2D g2 = (Graphics2D) g;
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(c.getBackground());
                g2.fillRoundRect(0, 0, c.getWidth(), c.getHeight(), 8, 8);
                super.paint(g, c);
            }
        });
        // hover效果
        btn.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent evt) {
                btn.setBackground(bgColor.darker());
            }
            @Override
            public void mouseExited(java.awt.event.MouseEvent evt) {
                btn.setBackground(bgColor);
            }
        });
        return btn;
    }

    // 获取选中的在线用户
    private String getSelectedUser() {
        return onlineUserList.getSelectedValue();
    }

    // 结束通话
    private void stopCall() {
        isCalling.set(false); // 使用AtomicBoolean的set()方法
        SwingUtilities.invokeLater(() -> {
            startCallBtn.setEnabled(true);
            stopCallBtn.setEnabled(false);
            statusLabel.setText("通话已结束");
            msgTextArea.append("我：结束通话\n");
        });
        // 中断线程（优雅退出）
        if (captureThread != null) captureThread.interrupt();
        if (playThread != null) playThread.interrupt();
        // 3秒后重置状态
        new Thread(() -> {
            try {
                Thread.sleep(3000);
                SwingUtilities.invokeLater(() -> {
                    statusLabel.setText("就绪");
                });
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }).start();
    }

    // 启动消息接收线程（复用原有逻辑，适配UI）
    private void startReceiveMessageThread() {
        new Thread(() -> {
            try {
                String message;
                while ((message = in.readLine()) != null) {
                    // 处理在线用户列表更新（服务端扩展：推送在线用户）
                    if (message.startsWith("ONLINE_USERS:")) {
                        String[] users = message.substring(12).split(",");
                        SwingUtilities.invokeLater(() -> {
                            userListModel.clear();
                            for (String user : users) {
                                if (!user.equals(userName)) { // 不显示自己
                                    userListModel.addElement(user);
                                }
                            }
                        });
                    }
                    // 处理语音消息
                    else if (message.startsWith("VOICE_FROM:")) {
                        String[] parts = message.split(":", 3);
                        final String fromUser = parts[1]; // 声明为final
                        final int audioLength = Integer.parseInt(parts[2]); // 声明为final
                        // 读取语音数据
                        byte[] audioData = new byte[audioLength];
                        int bytesRead = 0;
                        while (bytesRead < audioLength) {
                            bytesRead += inputStream.read(audioData, bytesRead, audioLength - bytesRead);
                        }
                        // UI线程更新
                        SwingUtilities.invokeLater(() -> {
                            msgTextArea.append(fromUser + "：发送了语音消息，正在播放...\n");
                            statusLabel.setText("正在播放" + fromUser + "的语音消息");
                        });
                        // 播放语音
                        AudioUtils.playAudio(audioData);
                        SwingUtilities.invokeLater(() -> {
                            statusLabel.setText("就绪");
                        });
                    }
                    // 普通文本消息
                    else {
                        final String finalMessage = message; // 声明为final
                        SwingUtilities.invokeLater(() -> {
                            msgTextArea.append(finalMessage + "\n");
                        });
                    }
                }
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    JOptionPane.showMessageDialog(this, "与服务端断开连接：" + e.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                    System.exit(1);
                });
            }
        }).start();
    }

    // 关闭资源（窗口关闭时调用）
    private void closeResources() {
        try {
            if (isCalling.get()) stopCall();
            if (in != null) in.close();
            if (inputStream != null) inputStream.close();
            if (out != null) out.close();
            if (tcpSocket != null) tcpSocket.close();
            if (udpSocket != null) udpSocket.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // 登录窗口（启动时先输入IP和用户名）
    public static void showLoginWindow() {
        JFrame loginFrame = new JFrame("LanChat - 登录");
        loginFrame.setSize(400, 250);
        loginFrame.setDefaultCloseOperation(EXIT_ON_CLOSE);
        loginFrame.setLocationRelativeTo(null);
        loginFrame.setResizable(false);

        // 登录面板
        JPanel loginPanel = new JPanel(new GridBagLayout());
        loginPanel.setBorder(new EmptyBorder(20, 20, 20, 20));
        loginPanel.setBackground(Color.WHITE);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(8, 8, 8, 8);

        // 服务端IP输入
        JLabel ipLabel = new JLabel("服务端IP：");
        ipLabel.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        gbc.gridx = 0;
        gbc.gridy = 0;
        loginPanel.add(ipLabel, gbc);

        JTextField ipField = new JTextField();
        ipField.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        ipField.setText("127.0.0.1"); // 默认本机
        gbc.gridx = 1;
        gbc.gridy = 0;
        gbc.weightx = 1.0;
        loginPanel.add(ipField, gbc);

        // 用户名输入
        JLabel nameLabel = new JLabel("用户名：");
        nameLabel.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.weightx = 0;
        loginPanel.add(nameLabel, gbc);

        JTextField nameField = new JTextField();
        nameField.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        gbc.gridx = 1;
        gbc.gridy = 1;
        gbc.weightx = 1.0;
        loginPanel.add(nameField, gbc);

        // 登录按钮
        JButton loginBtn = new JButton("登录");
        loginBtn.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        loginBtn.setBackground(new Color(30, 144, 255));
        loginBtn.setForeground(Color.WHITE);
        loginBtn.setBorderPainted(false);
        loginBtn.setFocusPainted(false);
        loginBtn.setBorder(new EmptyBorder(8, 16, 8, 16));
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.gridwidth = 2;
        gbc.anchor = GridBagConstraints.CENTER;
        loginPanel.add(loginBtn, gbc);

        loginFrame.add(loginPanel);

        // 登录按钮事件：修复lambda变量final问题
        loginBtn.addActionListener(e -> {
            final String serverIp = ipField.getText().trim();
            final String userName = nameField.getText().trim();
            if (serverIp.isEmpty() || userName.isEmpty()) {
                JOptionPane.showMessageDialog(loginFrame, "IP和用户名不能为空！", "提示", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            // 关闭登录窗口，启动主窗口
            loginFrame.dispose();
            ChatClientUI clientUI = new ChatClientUI(serverIp, userName);
            clientUI.setVisible(true);
            // 窗口关闭时释放资源
            clientUI.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosing(java.awt.event.WindowEvent evt) {
                    clientUI.closeResources();
                }
            });
        });

        loginFrame.setVisible(true);
    }

    // 主方法：启动UI
    public static void main(String[] args) {
        // 确保UI在EDT线程中运行
        SwingUtilities.invokeLater(ChatClientUI::showLoginWindow);
    }
}