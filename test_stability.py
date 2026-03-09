import websocket
import time
import json
import statistics
from datetime import datetime

# 连接配置
URL = "ws://127.0.0.1:8765"
TEST_DURATION_SECONDS = 30
PING_INTERVAL_SECONDS = 0.5  # 增加测试频率

def test_stability():
    print(f"[{datetime.now().strftime('%H:%M:%S')}] 正在连接到 {URL} 进行高精度稳定性测试...")
    
    try:
        ws = websocket.create_connection(URL, timeout=5)
        print("✓ 连接成功!")
    except Exception as e:
        print(f"✗ 连接失败: {e}")
        print("请确保手机端已开启 WebSocket 服务且 ADB forward 正常。")
        return

    latencies = []
    success_count = 0
    fail_count = 0
    start_time = time.time()

    print(f"正在采集数据 (每 {PING_INTERVAL_SECONDS}s 发送一次)...")
    
    try:
        while time.time() - start_time < TEST_DURATION_SECONDS:
            ping_start = time.perf_counter()
            try:
                ws.send("ping")
                response = ws.recv()
                ping_end = time.perf_counter()
                
                latency = (ping_end - ping_start) * 1000 # 毫秒
                latencies.append(latency)
                success_count += 1
                
                # print(f"  [{datetime.now().strftime('%H:%M:%S')}] Ping: {latency:.4f}ms")
            except Exception as e:
                fail_count += 1
                print(f"  [{datetime.now().strftime('%H:%M:%S')}] 错误: {e}")
                
            time.sleep(PING_INTERVAL_SECONDS)
            
    except KeyboardInterrupt:
        print("\n测试被中断。")
    finally:
        ws.close()

    # 输出统计报告
    print("\n" + "="*50)
    print("           QuaKeHelper 连接稳定性报告")
    print("="*50)
    print(f"测试时间   : {datetime.now().strftime('%Y-%m-%d %H:%M:%S')}")
    print(f"持续时间   : {TEST_DURATION_SECONDS}s")
    print(f"总请求数   : {success_count + fail_count}")
    print(f"成功次数   : {success_count}")
    print(f"失败次数   : {fail_count}")
    
    if success_count > 0:
        success_rate = (success_count / (success_count + fail_count)) * 100
        print(f"成功率     : {success_rate:.2f}%")
        print(f"平均响应时间: {statistics.mean(latencies):.4f} ms")
        print(f"最小响应时间: {min(latencies):.4f} ms")
        print(f"最大响应时间: {max(latencies):.4f} ms")
        if len(latencies) > 1:
            print(f"响应时间抖动: {statistics.stdev(latencies):.4f} ms")
    else:
        print("成功率     : 0.00%")
    
    print("-" * 50)
    if success_rate > 99 and statistics.mean(latencies or [100]) < 10:
        print("结论: 连接非常稳定，延迟极低!")
    elif success_rate > 95:
        print("结论: 连接正常，延迟尚可。")
    else:
        print("结论: 连接存在波动，建议检查数据线或 Wi-Fi。")
    print("="*50)

if __name__ == "__main__":
    test_stability()
