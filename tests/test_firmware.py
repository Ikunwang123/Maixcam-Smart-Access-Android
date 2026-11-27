import importlib.util
import json
import sys
import types
import unittest
from pathlib import Path
from unittest.mock import Mock

maix = types.ModuleType('maix')
for name in ['nn', 'camera', 'display', 'image', 'gpio', 'pinmap', 'time', 'network', 'uart', 'http', 'err', 'app']:
    setattr(maix, name, Mock())
sys.modules['maix'] = maix
path = Path(__file__).resolve().parents[1] / 'Android_main.py'
spec = importlib.util.spec_from_file_location('firmware', path)
firmware = importlib.util.module_from_spec(spec)
spec.loader.exec_module(firmware)

class Connection:
    def __init__(self, chunks=()):
        self.sent = []
        self.chunks = iter(chunks)
    def sendall(self, data): self.sent.append(json.loads(data.decode('utf-8')))
    def recv(self, n): return next(self.chunks, b'')
    def settimeout(self, value): pass
    def close(self): pass

class FirmwareTests(unittest.TestCase):
    def setUp(self):
        firmware.clients = []
        firmware.running = True
        firmware.stream_ip = '192.168.1.25'
        firmware.stream_port = 8000
        firmware.recognizer = types.SimpleNamespace(labels=['unknown', '张三'])
        firmware.wifi = Mock()
        firmware.light_state = 'unknown'
        firmware.UART0.reset_mock()

    def test_status_has_real_port_and_request_correlation(self):
        conn = Connection()
        firmware.process_command(json.dumps({'action': 'get_status', 'request_id': 's1'}), conn)
        self.assertEqual(conn.sent[0]['request_id'], 's1')
        self.assertEqual(conn.sent[0]['data']['face_count'], 1)
        self.assertEqual(conn.sent[0]['data']['stream_port'], 8000)
        self.assertIn(':8000/', conn.sent[0]['data']['stream_url'])

    def test_network_change_and_loss_clear_stale_address(self):
        conn = Connection()
        firmware.clients = [conn]
        firmware.wifi.get_ip.return_value = '192.168.1.99'
        firmware.refresh_network()
        self.assertEqual(firmware.stream_ip, '192.168.1.99')
        self.assertIn('192.168.1.99', conn.sent[-1]['stream_url'])
        firmware.wifi.get_ip.return_value = '0.0.0.0'
        firmware.refresh_network()
        self.assertIsNone(firmware.stream_ip)
        self.assertIsNone(conn.sent[-1]['stream_url'])

    def test_screen_displays_current_ip_and_actual_ports(self):
        img = Mock()
        img.width.return_value, img.height.return_value = 320, 224
        firmware.draw_network_info(img)
        texts = [call.args[2] for call in img.draw_string.call_args_list]
        self.assertEqual(texts, ['IP: 192.168.1.25', 'TCP:8888 VIDEO:8000'])
        firmware.stream_ip = None
        firmware.draw_network_info(img)
        self.assertIn('WAIT WIFI', img.draw_string.call_args_list[-2].args[2])

    def test_unlock_response_does_not_claim_door_sensor_confirmation(self):
        conn = Connection()
        firmware.process_command('{"action":"unlock","request_id":"u1"}', conn)
        firmware.UART0.write_str.assert_called_once_with('UN_LOCK')
        self.assertEqual(conn.sent[0]['request_id'], 'u1')
        self.assertTrue(conn.sent[0]['success'])
        self.assertIn('无门磁反馈', conn.sent[0]['message'])

    def test_split_multibyte_utf8_command(self):
        payload = (json.dumps({'action': 'remove_face', 'params': {'label': '张三'}}, ensure_ascii=False) + '\n').encode('utf-8')
        conn = Connection([bytes([b]) for b in payload])
        firmware.remove_face_by_label = Mock(return_value=(True, 'done'))
        firmware.handle_client(conn, ('127.0.0.1', 5000))
        firmware.remove_face_by_label.assert_called_once_with('张三')

    def test_existing_client_without_request_id_remains_compatible(self):
        conn = Connection()
        firmware.process_command('{"action":"ping"}', conn)
        self.assertEqual(conn.sent[0]['action'], 'pong')
        self.assertNotIn('request_id', conn.sent[0])

if __name__ == '__main__': unittest.main(verbosity=2)
