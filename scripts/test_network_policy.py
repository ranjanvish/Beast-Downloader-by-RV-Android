from pathlib import Path
import importlib.util, socket, unittest
from unittest.mock import patch
root=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('network_policy',root/'app/src/main/assets/network_policy.py')
policy=importlib.util.module_from_spec(spec);spec.loader.exec_module(policy)
class Socket:family=socket.AF_INET
class PolicyTest(unittest.TestCase):
 def test_private_destinations(self):
  for ip in ['127.0.0.1','10.0.0.1','169.254.169.254','100.64.0.1','192.0.2.1','::1','fc00::1','::ffff:127.0.0.1','224.0.0.1']:
   with self.assertRaises((OSError,ValueError)):policy.public_ip(ip)
 def test_only_https_port(self):
  for port in [0,21,22,80,8080]:
   with self.assertRaises(OSError):policy.destination(Socket(),('example.com',port))
 def test_dns_pinned_to_numeric_ip(self):
  answer=[(socket.AF_INET,socket.SOCK_STREAM,6,'',('8.8.8.8',443))]
  with patch.object(socket,'getaddrinfo',return_value=answer):self.assertEqual(policy.destination(Socket(),('public.example',443)),('8.8.8.8',443))
 def test_mixed_dns_is_rejected(self):
  answer=[(socket.AF_INET,socket.SOCK_STREAM,6,'',('8.8.8.8',443)),(socket.AF_INET,socket.SOCK_STREAM,6,'',('127.0.0.1',443))]
  with patch.object(socket,'getaddrinfo',return_value=answer):
   with self.assertRaises(OSError):policy.destination(Socket(),('public.example',443))
 def test_direct_bypass_audited(self):
  for address in [('localhost',443),('127.0.0.1',443),('8.8.8.8',80)]:
   with self.assertRaises((OSError,ValueError)):policy.audit('socket.connect',(Socket(),address))
 def test_listening_disallowed(self):
  with self.assertRaises(OSError):policy.audit('socket.bind',())
if __name__=='__main__':unittest.main(verbosity=2)
