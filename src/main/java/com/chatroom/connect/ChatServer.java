package com.chatroom.connect;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ChatServer {
    // 存储在线客户端（key：客户端名称，value：客户端Socket）
    private static Map<String, Socket> onlineClients = new HashMap<>();
    // 线程池处理多客户端
    private static ExecutorService executor = Executors.newCachedThreadPool();

    public static void main(String[] args) {
        // 启动TCP服务端，监听客户端连接
        try (ServerSocket tcpServerSocket = new ServerSocket(CommonConstants.TCP_PORT)) {
            System.out.println("TCP服务端已启动，端口：" + CommonConstants.TCP_PORT);
            System.out.println("UDP语音服务已启动，端口：" + CommonConstants.UDP_PORT);

            // 单独启动UDP线程处理语音通话
            new Thread(() -> handleUdpVoice()).start();

            // 循环接收客户端连接
            while (true) {
                Socket clientSocket = tcpServerSocket.accept();
                System.out.println("新客户端连接：" + clientSocket.getInetAddress());
                // 为每个客户端分配独立线程处理
                executor.submit(new ClientHandler(clientSocket));
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // 处理UDP实时语音通话
    private static void handleUdpVoice() {
        try (DatagramSocket udpSocket = new DatagramSocket(CommonConstants.UDP_PORT)) {
            byte[] buffer = new byte[CommonConstants.BUFFER_SIZE];
            while (true) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                udpSocket.receive(packet); // 接收语音数据

                // 解析数据包：前16字节是目标用户名，后面是语音数据
                String targetUserName = new String(buffer, 0, 16).trim();
                byte[] audioData = Arrays.copyOfRange(buffer, 16, packet.getLength());

                // 根据用户名找到目标客户端，转发语音数据
                Socket targetSocket = onlineClients.get(targetUserName);
                if (targetSocket != null) {
                    InetAddress targetAddr = targetSocket.getInetAddress();
                    DatagramPacket sendPacket = new DatagramPacket(
                            audioData, audioData.length, targetAddr, CommonConstants.UDP_PORT
                    );
                    udpSocket.send(sendPacket); // 转发语音数据到目标客户端
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // 处理单个客户端的TCP消息
    private static class ClientHandler implements Runnable {
        private Socket clientSocket;
        private BufferedReader in; // 字符流：处理文本消息
        private InputStream inputStream; // 字节流：处理语音二进制数据
        private PrintWriter out;
        private String clientName;

        public ClientHandler(Socket socket) {
            this.clientSocket = socket;
            try {
                // 初始化流（关键：区分字符流和字节流）
                inputStream = socket.getInputStream(); // 字节流：读取语音数据
                in = new BufferedReader(new InputStreamReader(inputStream)); // 字符流：读取文本
                out = new PrintWriter(socket.getOutputStream(), true); // 字符流：发送文本
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        @Override
        public void run() {
            try {
                // 第一步：接收客户端的用户名
                clientName = in.readLine();
                if (clientName == null || clientName.isEmpty()) {
                    clientSocket.close();
                    return;
                }
                onlineClients.put(clientName, clientSocket);
                System.out.println("客户端[" + clientName + "]上线，当前在线：" + onlineClients.size());
                broadcastOnlineUsers(); // 推送在线用户列表给所有客户端
                // 第二步：循环接收客户端消息
                String message;
                while ((message = in.readLine()) != null) {
                    if ("exit".equalsIgnoreCase(message)) {
                        break; // 客户端退出
                    }
                    // 区分普通文本消息和语音消息（语音消息以VOICE:开头）
                    if (message.startsWith("VOICE:")) {
                        // 语音消息：VOICE:目标用户名:语音数据长度
                        String[] parts = message.split(":", 3);
                        if (parts.length != 3) {
                            out.println("错误：语音消息格式不正确！");
                            continue;
                        }
                        String targetName = parts[1];
                        int audioLength;
                        try {
                            audioLength = Integer.parseInt(parts[2]);
                        } catch (NumberFormatException e) {
                            out.println("错误：语音数据长度格式错误！");
                            continue;
                        }
                        // 读取语音数据（关键修复：用字节流读取，循环确保完整接收）
                        byte[] audioData = new byte[audioLength];
                        int bytesRead = 0;
                        while (bytesRead < audioLength) {
                            int read = inputStream.read(audioData, bytesRead, audioLength - bytesRead);
                            if (read == -1) { // 客户端断开连接
                                break;
                            }
                            bytesRead += read;
                        }
                        if (bytesRead != audioLength) {
                            out.println("错误：接收语音数据不完整！");
                            continue;
                        }
                        // 转发语音数据到目标客户端
                        sendVoiceMessage(targetName, audioData);
                    } else {
                        // 普通文本消息，广播给所有在线客户端
                        broadcastMessage(clientName + ": " + message);
                    }
                }
            } catch (IOException e) {
                System.out.println("客户端[" + clientName + "]连接异常：" + e.getMessage());
            } finally {
                // 客户端断开连接，清理资源
                try {
                    if (in != null) in.close();
                    if (inputStream != null) inputStream.close();
                    if (out != null) out.close();
                    clientSocket.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
                onlineClients.remove(clientName);
                System.out.println("客户端[" + clientName + "]下线，当前在线：" + onlineClients.size());
                broadcastOnlineUsers(); // 推送更新后的在线用户列表
            }
        }

        // 广播文本消息给所有在线客户端
        private void broadcastMessage(String message) {
            // 遍历副本，避免并发修改异常
            Map<String, Socket> copyClients = new HashMap<>(onlineClients);
            for (Map.Entry<String, Socket> entry : copyClients.entrySet()) {
                Socket socket = entry.getValue();
                try {
                    PrintWriter pw = new PrintWriter(socket.getOutputStream(), true);
                    pw.println(message);
                } catch (IOException e) {
                    System.out.println("广播消息给[" + entry.getKey() + "]失败：" + e.getMessage());
                }
            }
        }

        // 转发语音消息给指定客户端（修复：用字节流发送）
        private void sendVoiceMessage(String targetName, byte[] audioData) {
            Socket targetSocket = onlineClients.get(targetName);
            if (targetSocket != null) {
                try {
                    // 1. 先发送语音消息通知（文本）
                    PrintWriter pw = new PrintWriter(targetSocket.getOutputStream(), true);
                    pw.println("VOICE_FROM:" + clientName + ":" + audioData.length);

                    // 2. 再发送语音二进制数据（关键：用字节流）
                    OutputStream os = targetSocket.getOutputStream();
                    os.write(audioData);
                    os.flush();
                    out.println("语音消息已转发给[" + targetName + "]");
                } catch (IOException e) {
                    out.println("错误：转发语音给[" + targetName + "]失败：" + e.getMessage());
                    e.printStackTrace();
                }
            } else {
                // 目标客户端不在线，反馈给发送方
                out.println("错误：用户[" + targetName + "]不在线！");
            }
        }

        //为实现UI界面新增：广播在线用户列表给所有客户端
        private static void broadcastOnlineUsers() {
            // 拼接列表
            String userList = String.join(",", onlineClients.keySet());
            String broadcastMsg = "ONLINE_USERS:" + userList;
            // 广播
            Map<String, Socket> copyClients = new HashMap<>(onlineClients);
            for (Socket socket : copyClients.values()) {
                try {
                    PrintWriter pw = new PrintWriter(socket.getOutputStream(), true);
                    pw.println(broadcastMsg);
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }
    }
}
