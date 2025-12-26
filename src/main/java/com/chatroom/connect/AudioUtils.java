package com.chatroom.connect;

import javax.sound.sampled.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public class AudioUtils {
    // 音频格式（统一格式保证采集和播放兼容）
    public static AudioFormat getAudioFormat() {
        return new AudioFormat(
                CommonConstants.AUDIO_SAMPLE_RATE,
                CommonConstants.AUDIO_SAMPLE_BITS,
                CommonConstants.AUDIO_CHANNELS,
                true, // 有符号
                false // 小端序
        );
    }

    // 采集语音数据并返回字节数组
    public static byte[] captureAudio(int captureSeconds) throws LineUnavailableException, IOException {
        AudioFormat format = getAudioFormat();
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);

        // 检查音频设备是否支持
        if (!AudioSystem.isLineSupported(info)) {
            throw new LineUnavailableException("音频采集设备不支持！");
        }

        TargetDataLine line = (TargetDataLine) AudioSystem.getLine(info);
        line.open(format);
        line.start(); // 开始采集

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[CommonConstants.BUFFER_SIZE];
        long startTime = System.currentTimeMillis();

        // 采集指定时长的语音
        while (System.currentTimeMillis() - startTime < captureSeconds * 1000) {
            int bytesRead = line.read(buffer, 0, buffer.length);
            if (bytesRead > 0) {
                out.write(buffer, 0, bytesRead);
            }
        }

        // 停止采集并释放资源
        line.stop();
        line.close();
        return out.toByteArray();
    }

    // 播放语音字节数组
    public static void playAudio(byte[] audioData) throws LineUnavailableException, IOException {
        if (audioData == null || audioData.length == 0) {
            return;
        }
        AudioFormat format = getAudioFormat();
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);

        if (!AudioSystem.isLineSupported(info)) {
            throw new LineUnavailableException("音频播放设备不支持！");
        }

        SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
        line.open(format);
        line.start(); // 开始播放

        ByteArrayInputStream in = new ByteArrayInputStream(audioData);
        byte[] buffer = new byte[CommonConstants.BUFFER_SIZE];
        int bytesRead;
        while ((bytesRead = in.read(buffer)) != -1) {
            line.write(buffer, 0, bytesRead);
        }

        // 播放完成后释放资源
        line.drain(); // 清空缓冲区
        line.stop();
        line.close();
    }
}