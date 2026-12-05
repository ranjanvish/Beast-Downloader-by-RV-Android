import ipaddress, socket, sys
def public_ip(host):
    value = ipaddress.ip_address(host)
    if not value.is_global or value.is_multicast or value.is_unspecified or value.is_loopback or value.is_link_local:
        raise OSError('Non-public network destination blocked')
    if getattr(value, 'ipv4_mapped', None) is not None: public_ip(str(value.ipv4_mapped))
    return str(value)
original_connect = socket.socket.connect
original_connect_ex = socket.socket.connect_ex
def destination(sock, address):
    if sock.family not in (socket.AF_INET, socket.AF_INET6): raise OSError('Unsupported socket family')
    host, port = address[:2]
    if port != 443: raise OSError('Only HTTPS port 443 is permitted')
    answers = socket.getaddrinfo(host, port, sock.family, socket.SOCK_STREAM)
    if not answers: raise OSError('No public address found')
    for item in answers: public_ip(item[4][0])
    return answers[0][4]
def guarded_connect(sock, address): return original_connect(sock, destination(sock, address))
def guarded_connect_ex(sock, address): return original_connect_ex(sock, destination(sock, address))
socket.socket.connect = guarded_connect
socket.socket.connect_ex = guarded_connect_ex
def audit(event, args):
    if event == 'socket.connect':
        sock, address = args
        if sock.family not in (socket.AF_INET, socket.AF_INET6) or address[1] != 443: raise OSError('Unsafe network connection blocked')
        public_ip(address[0])
    elif event == 'socket.bind': raise OSError('Downloader cannot create listening sockets')
sys.addaudithook(audit)
