package com.chatroom.connect;

import javax.sound.sampled.*;
import java.io.*;
import java.net.*;
import java.util.Scanner;

public class ChatClient {
    private Socket tcpSocket;
    private BufferedReader in; // 字符流：处理文本消息
    private InputStream inputStream; // 新增：字节流：处理语音数据
    private PrintWriter out;
    private String userName;
    private DatagramSocket udpSocket;

    public static void main(String[] args) {
        new ChatClient().start();
    }

    public void start() {
        Scanner scanner = new Scanner(System.in);
        try {
            // 1. 连接TCP服务端
            System.out.print("请输入服务端IP（局域网）：");
            String serverIp = scanner.nextLine();
            tcpSocket = new Socket(serverIp, CommonConstants.TCP_PORT);
            udpSocket = new DatagramSocket();

            // 2. 初始化流（关键修改：新增字节输入流）
            inputStream = tcpSocket.getInputStream(); // 字节流：读取语音二进制数据
            in = new BufferedReader(new InputStreamReader(inputStream)); // 字符流：读取文本
            out = new PrintWriter(tcpSocket.getOutputStream(), true);

            // 3. 输入用户名
            System.out.print("请输入你的用户名：");
            userName = scanner.nextLine();
            out.println(userName);

            // 4. 启动线程接收服务端消息
            new Thread(this::receiveServerMessage).start();

            // 5. 控制台交互菜单
            while (true) {
                System.out.println("\n===== 聊天室菜单 =====");
                System.out.println("1. 发送文本消息");
                System.out.println("2. 发送语音消息（3秒）");
                System.out.println("3. 实时语音通话");
                System.out.println("4. 退出");
                System.out.print("请选择操作：");
                String choice = scanner.nextLine();

                switch (choice) {
                    case "1":
                        sendTextMessage(scanner);
                        break;
                    case "2":
                        sendVoiceMessage(scanner);
                        break;
                    case "3":
                        startVoiceCall(scanner);
                        break;
                    case "4":
                        out.println("exit");
                        closeResources();
                        return;
                    default:
                        System.out.println("无效选项！");
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // 接收服务端的消息（修复核心：用字节流读取语音数据）
    private void receiveServerMessage() {
        try {
            String message;
            while ((message = in.readLine()) != null) {
                if (message.startsWith("VOICE_FROM:")) {
                    String[] parts = message.split(":", 3);
                    String fromUser = parts[1];
                    int audioLength = Integer.parseInt(parts[2]);

                    // 关键修改：用inputStream（字节流）读取语音数据，而非BufferedReader
                    byte[] audioData = new byte[audioLength];
                    int bytesRead = 0;
                    // 循环读取，确保完整接收所有字节（防止数据截断）
                    while (bytesRead < audioLength) {
                        bytesRead += inputStream.read(audioData, bytesRead, audioLength - bytesRead);
                    }

                    System.out.println("\n收到[" + fromUser + "]的语音消息，正在播放...");
                    AudioUtils.playAudio(audioData);
                } else {
                    // 普通文本消息
                    System.out.println("\n" + message);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // 发送文本消息（无修改）
    private void sendTextMessage(Scanner scanner) {
        System.out.print("请输入文本消息：");
        String message = scanner.nextLine();
        out.println(message);
    }

    // 发送语音消息（无核心修改，流使用正确）
    private void sendVoiceMessage(Scanner scanner) {
        System.out.print("请输入接收方用户名：");
        String targetName = scanner.nextLine();
        try {
            System.out.println("正在录制语音（3秒）...");
            byte[] audioData = AudioUtils.captureAudio(3);
            out.println("VOICE:" + targetName + ":" + audioData.length);
            OutputStream os = tcpSocket.getOutputStream();
            os.write(audioData);
            os.flush();
            System.out.println("语音消息发送成功！");
        } catch (Exception e) {
            System.out.println("语音录制/发送失败：" + e.getMessage());
        }
    }

    // 实时语音通话（无修改）
    private void startVoiceCall(Scanner scanner) {
        System.out.print("请输入通话对象用户名：");
        String targetName = scanner.nextLine();

        new Thread(() -> {
            try {
                System.out.println("已开始和[" + targetName + "]通话，按回车结束...");
                AudioFormat format = AudioUtils.getAudioFormat();
                TargetDataLine captureLine = (TargetDataLine) AudioSystem.getLine(
                        new DataLine.Info(TargetDataLine.class, format)
                );
                captureLine.open(format);
                captureLine.start();

                byte[] buffer = new byte[CommonConstants.BUFFER_SIZE];
                InetAddress serverAddr = InetAddress.getByName(tcpSocket.getInetAddress().getHostAddress());

                while (!Thread.currentThread().isInterrupted()) {
                    int bytesRead = captureLine.read(buffer, 16, buffer.length - 16);
                    if (bytesRead > 0) {
                        byte[] nameBytes = targetName.getBytes();
                        System.arraycopy(nameBytes, 0, buffer, 0, Math.min(nameBytes.length, 16));
                        DatagramPacket packet = new DatagramPacket(
                                buffer, 16 + bytesRead, serverAddr, CommonConstants.UDP_PORT
                        );
                        udpSocket.send(packet);
                    }
                }

                captureLine.stop();
                captureLine.close();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();

        new Thread(() -> {
            try {
                byte[] buffer = new byte[CommonConstants.BUFFER_SIZE];
                while (!Thread.currentThread().isInterrupted()) {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    udpSocket.receive(packet);
                    AudioUtils.playAudio(buffer);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();

        scanner.nextLine();
        System.out.println("通话结束！");
        Thread.currentThread().interrupt();
    }

    // 关闭资源（新增关闭字节流）
    private void closeResources() {
        try {
            if (in != null) in.close();
            if (inputStream != null) inputStream.close(); // 关闭字节流
            if (out != null) out.close();
            if (tcpSocket != null) tcpSocket.close();
            if (udpSocket != null) udpSocket.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
        System.out.println("已退出聊天室！");
    }
}