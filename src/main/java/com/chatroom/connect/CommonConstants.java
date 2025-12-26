package com.chatroom.connect;

public class CommonConstants {
    // TCP 服务端端口（可靠传输文本/语音消息）
    public static final int TCP_PORT = 8888;
    // UDP 语音通话端口（实时语音传输）
    public static final int UDP_PORT = 9999;
    // 缓冲区大小（语音数据用较大缓冲区）
    public static final int BUFFER_SIZE = 4096;
    // 音频采样率（8kHz，平衡音质和传输效率）
    public static final int AUDIO_SAMPLE_RATE = 8000;
    // 音频通道数（单声道）
    public static final int AUDIO_CHANNELS = 1;
    // 音频采样位数（16位）
    public static final int AUDIO_SAMPLE_BITS = 16;
}