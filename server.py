from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from urllib.parse import urlparse, parse_qs
import json, secrets, threading, time, os
os.chdir(os.path.dirname(os.path.abspath(__file__)))
lock = threading.Lock()
peers = {}
class Handler(SimpleHTTPRequestHandler):
 def log_message(self,*args): pass
 def reply(self, obj):
  b=json.dumps(obj).encode(); self.send_response(200); self.send_header('Content-Type','application/json'); self.send_header('Cache-Control','no-store'); self.end_headers(); self.wfile.write(b)
 def do_POST(self):
  if self.path != '/api': return self.send_error(404)
  try:
   n=int(self.headers.get('Content-Length',0))
   if n>1000000: return self.send_error(413)
   d=json.loads(self.rfile.read(n)); op=d.get('op'); now=time.time()
   with lock:
    for k in list(peers):
     if now-peers[k]['time']>30: del peers[k]
    if op=='register':
     name=d.get('name') or secrets.token_hex(12)
     if name in peers: return self.reply({'error':'ID already in use'})
     token=secrets.token_hex(16); peers[name]={'token':token,'time':now,'q':[]}; return self.reply({'id':name,'token':token})
    name=d.get('id'); p=peers.get(name)
    if not p or p['token']!=d.get('token'): return self.reply({'error':'Disconnected'})
    p['time']=now
    if op=='poll': q=p['q']; p['q']=[]; return self.reply({'events':q})
    if op=='destroy': del peers[name]; return self.reply({'ok':True})
    if op=='send':
     target=peers.get(d.get('to'))
     if not target: return self.reply({'error':'Peer not found'})
     if len(target['q'])<300: target['q'].append({'from':name,'data':d.get('data')})
     return self.reply({'ok':True})
   self.reply({'error':'Invalid request'})
  except Exception: self.reply({'error':'Invalid request'})
if __name__=='__main__':
 print('Open http://127.0.0.1:18765 on host; other phones use http://HOST_LAN_IP:18765')
 ThreadingHTTPServer(('0.0.0.0',18765),Handler).serve_forever()
