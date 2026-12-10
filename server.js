'use strict';
const http = require('node:http');
const os = require('node:os');
const fs = require('node:fs');
const path = require('node:path');
const {randomBytes} = require('node:crypto');
const {pipeline} = require('node:stream/promises');
const {Transform} = require('node:stream');
const {createInterface} = require('node:readline/promises');
const token = () => randomBytes(16).toString('hex');
const pin = randomBytes(6).toString('hex');
const clients = new Map(), jobs = new Map();
const page = fs.readFileSync(path.join(__dirname,'index.html'));
const options = Object.entries(os.networkInterfaces()).flatMap(([name, rows]) =>
  rows.filter(i => i.family === 'IPv4' && /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(i.address) && !/virtual|vethernet|vpn|tailscale|wsl|docker/i.test(name)).map(i => ({...i,name})));
const ipv4 = s => s.split('.').reduce((v,x) => (v<<8) + Number(x),0);
async function start(){
  if (!options.length) throw Error('未找到私有 IPv4 局域网网卡');
  let nic = options[0];
  if (options.length > 1){
    options.forEach((n,i)=>console.log(i+1,n.name,n.address));
    const rl=createInterface({input:process.stdin,output:process.stdout});
    nic=options[Number(await rl.question('选择局域网网卡编号：'))-1]; rl.close();
    if (!nic) throw Error('无效网卡');
  }
  const server=http.createServer((q,r)=>handle(q,r).catch(()=>{if(!r.headersSent && !r.destroyed) r.writeHead(400); r.end();}));
  server.requestTimeout=0;
  server.headersTimeout=15000;
  server.listen(0,nic.address,()=>console.log('打开地址 http://'+nic.address+':'+server.address().port+'\n配对码 '+pin+'\n关闭窗口即可停止。'));
  async function handle(q,r){
    const authority=nic.address+':'+server.address().port;
    r.setHeader('Cache-Control','no-store');
    r.setHeader('X-Content-Type-Options','nosniff');
    r.setHeader('X-Frame-Options','DENY');
    const reply=(code,obj)=>{r.writeHead(code,{'Content-Type':'application/json'});r.end(JSON.stringify(obj));};
    if(q.headers.host!==authority || (ipv4(q.socket.remoteAddress)&ipv4(nic.netmask))!==(ipv4(nic.address)&ipv4(nic.netmask))) return reply(403,'局域网地址不匹配');
    const post=q.method==='POST';
    if(post && q.headers.origin!=='http://'+authority) return reply(403,'来源无效');
    if(q.method==='GET' && q.url==='/'){r.writeHead(200,{'Content-Type':'text/html; charset=utf-8'});return r.end(page);}
    async function body(){let b='';for await(const c of q){b+=c;if(b.length>2048)throw Error();}return JSON.parse(b);}
    if(post && q.url==='/pair'){
      const {code,name}=await body();
      if(code!==pin || clients.size>=64) return reply(403,'配对失败或会话已满');
      const id=token(), key=token();
      clients.set(key,{id,name:String(name||'设备').slice(0,32),seen:Date.now()});
      r.setHeader('Set-Cookie','lan='+key+'; HttpOnly; SameSite=Strict; Path=/');
      return reply(200,true);
    }
    const me=clients.get(/(?:^|; )lan=([a-f0-9]{32})(?:;|$)/.exec(q.headers.cookie||'')?.[1]);
    if(!me)return reply(401,'请先配对');
    me.seen=Date.now();
    if(q.url.startsWith('/update/'))return require('./updates')(q,r,reply,me);
    if(!post && q.url==='/state')return reply(200,{peers:[...clients.values()].filter(p=>p!==me && Date.now()-p.seen<30000).map(({id,name})=>({id,name})),jobs:[...jobs.values()].filter(j=>j.to===me.id || j.from===me.id).map(j=>({id:j.id,name:j.name,size:j.size,status:j.status,incoming:j.to===me.id,sender:j.sender}))});
    if(post && q.url==='/offer'){
      const {to,name,size}=await body();
      if(to===me.id || ![...clients.values()].some(p=>p.id===to && Date.now()-p.seen<30000) || jobs.size>=128 || !Number.isSafeInteger(size)||size<0 || typeof name!=='string'||!name.length||name.length>200||/[\\/:*?"<>|\x00-\x1f\x7f]/.test(name)||/[. ]$/.test(name)||/^(con|prn|aux|nul|com\d|lpt\d)(\.|$)/i.test(name))return reply(400,'文件名、大小或接收设备无效');
      const id=token(); jobs.set(id,{id,to,from:me.id,sender:me.name,name,size,status:'pending',time:Date.now()});return reply(200,id);
    }
    const match=/^\/(accept|reject|upload)\/([a-f0-9]{32})$/.exec(q.url);
    const j=match && jobs.get(match[2]);
    if(!post || !j)return reply(404,'请求不存在');
    if(match[1]==='reject' && me.id===j.to && j.status==='pending'){j.status='rejected';return reply(200,true);}
    if(match[1]==='accept' && me.id===j.to && j.status==='pending'){
      j.out=r;j.status='ready';j.time=Date.now();
      r.on('close',()=>{if(!r.writableFinished){j.status='failed';j.input?.destroy();}});
      return;
    }
    if(match[1]==='upload' && me.id===j.from && j.status==='ready' && q.headers['content-length']===String(j.size)){
      j.status='sending';j.input=q;
      const out=j.out;out.writeHead(200,{'Content-Type':'application/octet-stream','Content-Length':j.size,'Content-Disposition':"attachment; filename*=UTF-8''"+encodeURIComponent(j.name)});
      try{await pipeline(q,out);j.status='done';reply(200,true);}catch{j.status='failed';if(!r.destroyed)reply(409,'传输中断');}
      j.time=Date.now();delete j.input;delete j.out;return;
    }
    reply(403,'设备或接收状态不匹配');
  }
}
setInterval(()=>{for(const [id,j] of jobs)if(j.status!=='sending' && Date.now()-j.time>300000){j.out?.destroy();jobs.delete(id);}for(const [k,c] of clients)if(Date.now()-c.seen>86400000)clients.delete(k);},30000).unref();
start().catch(e=>{console.error(e.message);process.exitCode=1;});