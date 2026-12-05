"""Trusted entry point: pin public destinations and bound native worker resources."""
import ipaddress, os, resource, runpy, signal, socket, sys
pidfile, engine, *arguments = sys.argv[1:]
os.setsid()
with open(pidfile, 'w', encoding='ascii') as stream: stream.write(str(os.getpid()))
signal.signal(signal.SIGTERM, lambda *_: os.killpg(os.getpgrp(), signal.SIGKILL))
limit = 1536 * 1024**2 if sys.maxsize > 2**32 else 768 * 1024**2
# Android reserves large virtual address ranges; resident memory is monitored by the parent.
resource.setrlimit(resource.RLIMIT_CPU, (1800, 1800))
resource.setrlimit(resource.RLIMIT_FSIZE, (8 * 1024**3, 8 * 1024**3))
resource.setrlimit(resource.RLIMIT_NOFILE, (256, 256))
import network_policy
if engine == '--media':
    import subprocess
    raise SystemExit(subprocess.run(arguments, check=False).returncode)
sys.argv = [engine, *arguments]
runpy.run_path(engine, run_name='__main__')
