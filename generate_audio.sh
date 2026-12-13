#!/bin/bash

# 定义 15 个连续键位的频率 (C4 到 C6)
notes=(
    "c4:261.63" "d4:293.66" "e4:329.63" "f4:349.23" "g4:392.00" 
    "a4:440.00" "b4:493.88" "c5:523.25" "d5:587.33" "e5:659.25" 
    "f5:698.46" "g5:783.99" "a5:880.00" "b5:987.77" "c6:1046.50"
)

mkdir -p res/raw
rm -f res/raw/* # 清理旧文件

echo "开始生成 15 键高低音音频..."
for item in "${notes[@]}"; do
    note="${item%%:*}"
    freq="${item##*:}"
    echo "生成: ${note} (${freq}Hz)..."
    
    # 生成 PCM
    ffmpeg -y -loglevel error -f lavfi -i "sine=frequency=${freq}:duration=1.5" \
        -af "afade=t=in:st=0:d=0.05,afade=t=out:st=1.0:d=0.5" \
        -f s16le -acodec pcm_s16le -ar 44100 -ac 1 \
        "res/raw/note_${note}.pcm"
        
    # 生成 WAV (备用，如果你想用SoundPool可以用这个)
    ffmpeg -y -loglevel error -f lavfi -i "sine=frequency=${freq}:duration=1.5" \
        -af "afade=t=in:st=0:d=0.05,afade=t=out:st=1.0:d=0.5" \
        -acodec pcm_s16le -ar 44100 -ac 1 \
        "res/raw/note_${note}.wav"
done
echo "全部生成完毕！(共 15 个 PCM 和 15 个 WAV)"
