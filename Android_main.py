"""
AI 氛围门禁系统 - MaixCAM 端主程序
功能：HTTP JPEG 视频流(人脸检测识别)、串口控制LED和门锁、Socket 通信
作者：课程设计
版本：1.1 (屏幕网络地址、设备诊断和请求回执)
"""

import socket
import threading
import json
import time
import os
import math
import codecs
from maix import (
    nn, camera, display, image, 
    gpio, pinmap, time as maix_time, 
    network, uart, http, err, app
)


# ================== 1. 配置参数 ==================

# 网络配置
TCP_PORT = 8888               # Socket 服务端口
# HTTP 视频端口使用 JpegStreamer.port() 返回的实际值，不硬编码。
NETWORK_REFRESH_SECONDS = 2

# 串口控制LED配置（根据实际接线修改）
pinmap.set_pin_function("A16", "UART0_TX")
pinmap.set_pin_function("A17", "UART0_RX")
device = "/dev/ttyS0"
UART0 = uart.UART(device, 115200)

def LED_ON():
    data = "ON"
    UART0.write_str(data)
    print("sent:", data)

def LED_OFF():
    data = "OFF"
    UART0.write_str(data)
    print("sent:", data)

def LOCK():
    data = "LOCK"
    UART0.write_str(data)
    print("sent:", data)   

def UN_LOCK():
    data = "UN_LOCK"
    UART0.write_str(data)
    print("sent:", data)   

# 人脸识别配置
FACE_DETECT_THRESHOLD = 0.5   # 人脸检测阈值（越大越严格）
FACE_IOU_THRESHOLD = 0.45     # IOU 阈值
FACE_MATCH_THRESHOLD = 0.75   # 人脸匹配阈值
FEATURE_DB_PATH = "/root/faces.bin"  # 人脸特征库路径

# HTTP 推流配置
JPEG_QUALITY = 70             # JPEG 图像质量 (1-100)
CAMERA_WIDTH = 640
CAMERA_HEIGHT = 480


# ================== 2. 全局变量 ==================

# 识别器、摄像头、显示器
recognizer = None
cam = None
disp = None
http_streamer = None

# Socket 客户端列表
clients = []
clients_lock = threading.Lock()
message_send_lock = threading.Lock()

# 系统运行标志
running = True
started_at = time.monotonic()
current_fps = 0.0
last_frame_at = None
light_state = "unknown"  # 最近一次发出的串口指令，不代表硬件反馈
network_error = ""
wifi = None

# 事件去重（避免重复发送同一人脸事件）
last_face_event = {"timestamp": 0, "person": "", "cooldown": 3}  # 冷却 3 秒


# ================== 4. 人脸识别初始化 ==================

def init_face_recognizer():
    """初始化人脸识别器"""
    global recognizer

    try:
        # 创建识别器（使用内置模型）
        recognizer = nn.FaceRecognizer(
            detect_model="/root/models/yolov8n_face.mud",
            feature_model="/root/models/insghtface_webface_r50.mud",
            dual_buff=True
        )

        # 加载已保存的人脸库
        if os.path.exists(FEATURE_DB_PATH):
            recognizer.load_faces(FEATURE_DB_PATH)
            print(f"✅ 人脸库已加载，当前人数: {len(recognizer.labels) - 1}")
        else:
            print("ℹ️ 未找到人脸库，将创建新库")

        return True
    except Exception as e:
        print(f"❌ 人脸识别器初始化失败: {e}")
        return False


# ================== 5. 摄像头和显示初始化 ==================

def init_camera_display():
    """初始化摄像头和显示器"""
    global cam, disp

    try:
        cam = camera.Camera(
            recognizer.input_width(),
            recognizer.input_height(),
            recognizer.input_format()
        )
        # 显示器由 init_device_display 单独初始化，失败时仍可使用网络服务。
        print("✅ 摄像头初始化成功")
        return True
    except Exception as e:
        print(f"❌ 摄像头/显示器初始化失败: {e}")
        return False


def init_device_display():
    """启动时就显示网络地址，即使模型初始化失败也能查看 IP。"""
    global disp
    try:
        disp = display.Display()
        show_network_screen("Starting...")
    except Exception as e:
        disp = None
        print(f"显示器初始化失败，继续运行网络功能: {e}")


def draw_network_info(img):
    # ASCII 避免固件默认字体不包含中文。黑底提高摄像头背景上的可读性。
    y = max(0, img.height() - 48)
    img.draw_rect(0, y, img.width(), 48, color=image.COLOR_BLACK, thickness=-1)
    img.draw_string(4, y + 3, "IP: " + (stream_ip or "WAIT WIFI"),
                    color=image.COLOR_WHITE, scale=1.2)
    video = str(stream_port) if stream_port else "OFF"
    img.draw_string(4, y + 26, f"TCP:{TCP_PORT} VIDEO:{video}",
                    color=image.COLOR_WHITE)


def show_network_screen(message):
    if disp is not None:
        panel = image.Image(320, 240)
        panel.draw_rect(0, 0, 320, 240, color=image.COLOR_BLACK, thickness=-1)
        panel.draw_string(8, 12, "MaixCAM Access", color=image.COLOR_WHITE, scale=1.5)
        panel.draw_string(8, 50, message, color=image.COLOR_WHITE)
        draw_network_info(panel)
        disp.show(panel)


def refresh_network():
    """每次读取当前 Wi-Fi 地址，断网时清除旧 IP。"""
    global stream_ip, wifi, network_error
    previous = stream_ip
    try:
        if wifi is None:
            wifi = network.wifi.Wifi()
        address = wifi.get_ip()
        stream_ip = address if address and address != "0.0.0.0" else None
        network_error = "" if stream_ip else "Wi-Fi has no IP"
    except Exception as e:
        stream_ip = None
        network_error = str(e)
        wifi = None
    if previous != stream_ip:
        print(f"Network IP changed: {previous} -> {stream_ip}")
        broadcast_to_clients({"type": "system", "action": "network_changed",
                              "stream_url": get_stream_url(), "device_ip": stream_ip})


def network_monitor_task():
    while running and not app.need_exit():
        refresh_network()
        time.sleep(NETWORK_REFRESH_SECONDS)


def get_stream_url():
    return f"http://{stream_ip}:{stream_port}/" if stream_ip and stream_port else None


def get_device_status():
    with clients_lock:
        connected_clients = len(clients)
    camera_active = last_frame_at is not None and time.monotonic() - last_frame_at < 5
    labels = list(getattr(recognizer, "labels", []))
    return {
        "device_ip": stream_ip, "tcp_port": TCP_PORT,
        "stream_url": get_stream_url(), "stream_port": stream_port,
        "face_count": len([x for x in labels if x and x != "unknown"]),
        "clients": connected_clients, "uptime_seconds": int(time.monotonic() - started_at),
        "fps": round(current_fps, 1) if camera_active else 0,
        "camera_ready": camera_active, "display_ready": disp is not None,
        "light_command": light_state, "network_error": network_error,
        "timestamp": time.time()
    }


# ================== 6. HTTP JPEG 推流初始化 ==================

# 在全局变量区增加
stream_ip = None
stream_port = None

def init_http_stream():
    global http_streamer, stream_ip, stream_port

    try:
        http_streamer = http.JpegStreamer()
        http_streamer.start()
        
        stream_port = http_streamer.port()
        refresh_network()
        
        print(f"✅ HTTP JPEG 推流已启动: http://{stream_ip}:{stream_port}")
        return True
    except Exception as e:
        print(f"❌ HTTP JPEG 推流启动失败: {e}")
        return False

def handle_client(conn, addr):
    """处理单个客户端连接"""
    global running, stream_ip, stream_port

    print(f"🔗 客户端连接: {addr}")

    with clients_lock:
        clients.append(conn)

    # 发送欢迎消息，包含视频流地址
    welcome_msg = {
        "type": "system",
        "action": "connected",
        "message": "已连接到 AI 门禁系统",
        "stream_url": f"http://{stream_ip}:{stream_port}/" if stream_ip and stream_port else None,
        "timestamp": time.time()
    }
    try:
        with message_send_lock:
            conn.sendall((json.dumps(welcome_msg) + "\n").encode('utf-8'))
    except:
        pass

    # 循环接收客户端命令（按换行分隔 JSON）
    recv_buffer = ""
    decoder = codecs.getincrementaldecoder("utf-8")()
    try:
        conn.settimeout(1.0)
        while running:
            try:
                data = conn.recv(1024)
                if not data:
                    break

                recv_buffer += decoder.decode(data)
                if len(recv_buffer) > 65536:
                    raise ValueError("Command exceeds 64 KiB")
                while "\n" in recv_buffer:
                    line, recv_buffer = recv_buffer.split("\n", 1)
                    line = line.strip()
                    if line:
                        process_command(line, conn)
            except socket.timeout:
                continue
            except UnicodeDecodeError as e:
                print(f"⚠️ 收到非 UTF-8 数据: {e}")
            except Exception as e:
                print(f"⚠️ 客户端通信错误: {e}")
                break
    finally:
        with clients_lock:
            if conn in clients:
                clients.remove(conn)
        try:
            conn.close()
        except:
            pass
        print(f"🔌 客户端断开: {addr}")

# ================== 7. Socket 通信 ==================

def broadcast_to_clients(message):
    """向所有已连接的客户端广播消息"""
    with clients_lock:
        disconnected = []
        for client in clients:
            try:
                with message_send_lock:
                    client.sendall((json.dumps(message) + "\n").encode('utf-8'))
            except:
                disconnected.append(client)
        # 清理断开的连接
        for client in disconnected:
            clients.remove(client)



class ResponseConnection:
    """对响应补充请求编号，用于 App 区分并发请求及超时回复。"""
    def __init__(self, conn, request_id):
        self.conn = conn
        self.request_id = request_id

    def sendall(self, payload):
        response = json.loads(payload.decode("utf-8"))
        if self.request_id:
            response["request_id"] = self.request_id
        with message_send_lock:
            self.conn.sendall((json.dumps(response) + "\n").encode("utf-8"))


def process_command(cmd_str, conn):
    """处理客户端命令"""
    global light_state
    try:
        cmd = json.loads(cmd_str)
        action = cmd.get("action", "")
        conn = ResponseConnection(conn, cmd.get("request_id"))

        print(f"📨 收到命令: {action}")

        if action == "ping":
            # 心跳检测
            response = {"type": "response", "action": "pong", "timestamp": time.time()}
            conn.sendall((json.dumps(response) + "\n").encode('utf-8'))

        elif action == "unlock":
            # 远程开门
            UN_LOCK()
            response = {
                "type": "response",
                "action": "unlock_result",
                "success": True,
                "message": "开门串口指令已下发（无门磁反馈）",
                "timestamp": time.time()
            }
            conn.sendall((json.dumps(response) + "\n").encode('utf-8'))

        elif action == "set_light_on":
            # 开灯
            LED_ON()
            light_state = "on"
            response = {
                "type": "response",
                "action": "light_result",
                "success": True,
                "message": "灯光已开",
                "timestamp": time.time()
            }
            conn.sendall((json.dumps(response) + "\n").encode('utf-8'))

        elif action == "set_light_off":
            # 关灯
            LED_OFF()
            light_state = "off"
            response = {
                "type": "response",
                "action": "light_result",
                "success": True,
                "message": "灯光已关",
                "timestamp": time.time()
            }
            conn.sendall((json.dumps(response) + "\n").encode('utf-8'))

        elif action == "add_face":
            # 添加人脸（需配合识别）
            params = cmd.get("params", {})
            label = params.get("label", "User")
            result = add_face_from_current(label)
            response = {
                "type": "response",
                "action": "add_face_result",
                "success": result,
                "message": f"人脸 '{label}' {'添加成功' if result else '添加失败'}",
                "timestamp": time.time()
            }
            conn.sendall((json.dumps(response) + "\n").encode('utf-8'))

        elif action == "remove_face":
            # 删除指定标签的人脸
            params = cmd.get("params", {})
            label = str(params.get("label", "")).strip()
            if not label:
                success = False
                message = "参数错误：label 不能为空"
            else:
                success, message = remove_face_by_label(label)

            response = {
                "type": "response",
                "action": "remove_face_result",
                "label": label,
                "success": success,
                "message": message,
                "timestamp": time.time()
            }
            conn.sendall((json.dumps(response) + "\n").encode('utf-8'))

        elif action == "list_faces":
            # 返回当前设备端人脸库标签（来自 face.bin 加载结果）
            labels = []
            if recognizer and hasattr(recognizer, "labels"):
                labels = [x for x in list(recognizer.labels) if x and x != "unknown"]

            response = {
                "type": "response",
                "action": "list_faces_result",
                "success": True,
                "labels": labels,
                "count": len(labels),
                "timestamp": time.time()
            }
            conn.sendall((json.dumps(response) + "\n").encode('utf-8'))

        elif action == "get_status":
            # 获取系统状态
            status = {
                "type": "response",
                "action": "status",
                "data": get_device_status()
            }
            conn.sendall((json.dumps(status) + "\n").encode('utf-8'))

        else:
            response = {
                "type": "response",
                "action": "error",
                "message": f"未知命令: {action}",
                "timestamp": time.time()
            }
            conn.sendall((json.dumps(response) + "\n").encode('utf-8'))

    except json.JSONDecodeError as e:
        print(f"⚠️ JSON 解析错误: {e}")
    except Exception as e:
        print(f"⚠️ 命令处理错误: {e}")


def socket_server_task():
    """Socket 服务端主任务"""
    server_socket = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server_socket.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)

    try:
        server_socket.bind(('0.0.0.0', TCP_PORT))
        server_socket.listen(5)
        print(f"✅ Socket 服务已启动，监听端口: {TCP_PORT}")
        print(f"   等待 Android 端连接...")

        while running:
            try:
                server_socket.settimeout(1.0)
                conn, addr = server_socket.accept()
                # 为每个客户端创建独立线程
                client_thread = threading.Thread(
                    target=handle_client,
                    args=(conn, addr),
                    daemon=True
                )
                client_thread.start()
            except socket.timeout:
                continue
            except Exception as e:
                if running:
                    print(f"⚠️ Socket 接受连接错误: {e}")

    except Exception as e:
        print(f"❌ Socket 服务启动失败: {e}")
    finally:
        server_socket.close()


# ================== 8. 人脸识别主循环 ==================

def should_send_event(person_name):
    """判断是否应该发送事件（防止重复）"""
    now = time.time()
    if (now - last_face_event["timestamp"] > last_face_event["cooldown"] or
        last_face_event["person"] != person_name):
        last_face_event["timestamp"] = now
        last_face_event["person"] = person_name
        return True
    return False


def get_label_by_class_id(class_id):
    """安全获取标签，避免识别库动态变化导致下标越界"""
    labels = list(getattr(recognizer, "labels", []))
    if class_id < 0 or class_id >= len(labels):
        return "unknown"
    return labels[class_id]


def get_draw_name(person_name, class_id):
    """draw_string 对中文支持有限，叠字统一转换为 ASCII 可显示内容"""
    if not person_name or person_name == "unknown":
        return "unknown"

    ascii_name = person_name.encode("ascii", "ignore").decode("ascii").strip()
    if ascii_name:
        return ascii_name[:16]

    return f"id{class_id}"


def face_recognition_loop():
    """人脸识别主循环"""
    global running, last_face_event, http_streamer, disp, current_fps, last_frame_at

    print("🎯 人脸识别已启动")
    fps_started = time.monotonic()
    frames = 0

    while running and not app.need_exit():
        try:
            # 读取摄像头画面
            img = cam.read()
            # 执行人脸识别
            faces = recognizer.recognize(
                img,
                FACE_DETECT_THRESHOLD,
                FACE_IOU_THRESHOLD,
                FACE_MATCH_THRESHOLD
            )

            # 处理识别结果
            detected_person = None
            detected_unknown = False
            unknown_score = 0.0

            for obj in faces:
                # 绘制人脸框
                img.draw_rect(obj.x, obj.y, obj.w, obj.h, color=image.COLOR_RED)

                # 绘制关键点
                radius = math.ceil(obj.w / 10)
                img.draw_keypoints(obj.points, image.COLOR_RED,
                                   size=radius if radius < 5 else 4)

                # 获取人名和置信度
                person_name = get_label_by_class_id(obj.class_id)
                score = obj.score
                print(f"人名:{person_name}")
                # 绘制标签
                draw_name = get_draw_name(person_name, obj.class_id)
                msg = f'{draw_name}: {score:.2f}'
                img.draw_string(obj.x, obj.y - 10, msg, color=image.COLOR_RED)

                # 记录第一个识别到的人
                if detected_person is None and person_name != "unknown":
                    detected_person = person_name
                elif person_name == "unknown":
                    detected_unknown = True
                    if score > unknown_score:
                        unknown_score = score

            last_frame_at = time.monotonic()
            frames += 1
            elapsed = last_frame_at - fps_started
            if elapsed >= 1:
                current_fps = frames / elapsed
                fps_started, frames = last_frame_at, 0
            draw_network_info(img)
            if disp is not None:
                try:
                    disp.show(img)
                except Exception as e:
                    print(f"屏幕显示失败，保留识别与推流: {e}")
                    disp = None

            # HTTP JPEG 推流
            if http_streamer:
                try:
                    jpeg_data = img.to_jpeg(quality=JPEG_QUALITY)
                    http_streamer.write(jpeg_data)
                except Exception as e:
                    print(f"⚠️ 推流失败: {e}")

            # 处理人脸事件
            if detected_person:
                # 认识的人
                if should_send_event(detected_person):
                    # 发送事件给所有客户端
                    event = {
                        "type": "face_event",
                        "person": detected_person,
                        "known": True,
                        "timestamp": time.time()
                    }
                    broadcast_to_clients(event)
                    print(f"👤 识别到: {detected_person}")
            elif detected_unknown:
                if should_send_event("unknown"):
                    event = {
                        "type": "face_event",
                        "person": "陌生人",
                        "known": False,
                        "score": round(float(unknown_score), 2),
                        "timestamp": time.time()
                    }
                    broadcast_to_clients(event)
                    print("⚠️ 检测到陌生人")

            # 短暂休眠
            time.sleep(0.05)

        except Exception as e:
            print(f"⚠️ 人脸识别循环错误: {e}")
            time.sleep(0.1)


def add_face_from_current(label):
    """从当前画面添加人脸到库"""
    global recognizer, cam

    try:
        img = cam.read()
        faces = recognizer.recognize(
            img,
            FACE_DETECT_THRESHOLD,
            FACE_IOU_THRESHOLD,
            FACE_MATCH_THRESHOLD,
            True,
            True  # 返回特征数据
        )

        for obj in faces:
            # 根据是否为已知人脸选择不同颜色
            color = image.COLOR_RED if obj.class_id == 0 else image.COLOR_GREEN
            # 绘制人脸框
            img.draw_rect(obj.x, obj.y, obj.w, obj.h, color=color)
            # 绘制人脸关键点
            radius = math.ceil(obj.w / 10)
            img.draw_keypoints(obj.points, color, size=radius if radius < 5 else 4)
            # 绘制标签和置信度
            person_name = get_label_by_class_id(obj.class_id)
            draw_name = get_draw_name(person_name, obj.class_id)
            msg = f'{draw_name}: {obj.score:.2f}'
            img.draw_string(obj.x, obj.y - 10, msg, color=color)

        if len(faces) > 0:
            # 取第一个人脸
            face = faces[0]
            if face.class_id == 0:  # 未知人脸
                recognizer.add_face(face, label)
                recognizer.save_faces(FEATURE_DB_PATH)
                print(f"✅ 已添加人脸: {label}")
                return True
            else:
                print(f"⚠️ 人脸已存在于库中")
                return False
        else:
            print(f"⚠️ 未检测到人脸")
            return False

    except Exception as e:
        print(f"❌ 添加人脸失败: {e}")
        return False


def remove_face_by_label(label):
    """按标签删除人脸，并持久化到人脸库文件"""
    global recognizer

    try:
        if not recognizer:
            return False, "识别器未初始化"

        labels = list(getattr(recognizer, "labels", []))
        if label.lower() == "unknown":
            return False, "不能删除 unknown 标签"
        if label not in labels:
            return False, f"人脸 '{label}' 不存在"

        # 可能存在同名多条特征，按初始同名数量执行删除
        removed_count = labels.count(label)
        if removed_count == 0:
            return False, f"人脸 '{label}' 不存在"

        for _ in range(removed_count):
            try:
                remove_ret = recognizer.remove_face(label=label)
            except TypeError:
                # 兼容仅支持位置参数的版本
                remove_ret = recognizer.remove_face(-1, label)

            if not is_err_none(remove_ret):
                return False, f"remove_face 失败: {remove_ret}"

        save_ret = recognizer.save_faces(FEATURE_DB_PATH)
        if not is_err_none(save_ret):
            return False, f"save_faces 失败: {save_ret}"

        # 尝试重载校验。部分固件在人脸库为空时可能返回错误码，不应误判删除失败。
        load_warning = ""
        try:
            load_ret = recognizer.load_faces(FEATURE_DB_PATH)
            if not is_err_none(load_ret):
                load_warning = f"load_faces 警告: {load_ret}"
                print(f"⚠️ {load_warning}")
        except Exception as e:
            load_warning = f"load_faces 异常: {e}"
            print(f"⚠️ {load_warning}")

        if label in list(getattr(recognizer, "labels", [])):
            return False, f"删除后仍存在标签: {label}"

        print(f"✅ 已删除人脸: {label}, 共 {removed_count} 条")
        msg = f"人脸 '{label}' 删除成功，共删除 {removed_count} 条"
        if load_warning:
            msg += "（人脸库已清空时该警告可忽略）"
        return True, msg

    except Exception as e:
        print(f"❌ 删除人脸失败: {e}")
        return False, f"删除失败: {e}"


def is_err_none(ret):
    """兼容 maix.err.Err 和可转数值返回值，统一判断是否成功"""
    if ret is None:
        return True

    if isinstance(ret, bool):
        return ret

    try:
        if ret == err.Err.ERR_NONE:
            return True
    except Exception:
        pass

    try:
        return int(ret) == 0
    except Exception:
        pass

    text = str(ret)
    return text == "0" or "ERR_NONE" in text


# ================== 10. 主函数 ==================

def main():
    global running

    print("=" * 50)
    print("🤖 AI 氛围门禁系统 - MaixCAM 端")
    print("=" * 50)

    refresh_network()
    init_device_display()
    threading.Thread(target=network_monitor_task, daemon=True).start()

    # 1. 初始化人脸识别
    if not init_face_recognizer():
        print("❌ 人脸识别初始化失败，程序退出")
        show_network_screen("Model init failed")
        running = False
        return

    # 2. 初始化摄像头
    if not init_camera_display():
        print("❌ 摄像头初始化失败，程序退出")
        show_network_screen("Camera init failed")
        running = False
        return

    # 3. 初始化 HTTP JPEG 推流
    if not init_http_stream():
        print("⚠️ HTTP 推流初始化失败，将继续运行但无视频流")

    # 4. 启动 Socket 服务（独立线程）
    socket_thread = threading.Thread(target=socket_server_task, daemon=True)
    socket_thread.start()

    print("\n" + "=" * 50)
    print("✅ 系统初始化完成！")
    print("=" * 50)
    print("\n📱 通信接口信息：")
    print(f"   - Socket 端口: {TCP_PORT}")
    print(f"   - 人脸库路径: {FEATURE_DB_PATH}")
    print("\n💡 提示：")
    print("   - 按 Ctrl+C 停止程序")
    print("   - 将人脸正对摄像头，系统会自动识别")
    print("   - 通过 Android 端发送命令控制开门和灯光")
    print("\n")
    
    # 5. 运行人脸识别主循环（主线程）
    try:
        face_recognition_loop()
    except KeyboardInterrupt:
        print("\n🛑 收到停止信号，正在退出...")
    finally:
        running = False
        if http_streamer:
            http_streamer.stop()
        print("👋 系统已停止")


if __name__ == "__main__":
    main()
