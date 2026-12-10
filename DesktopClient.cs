using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Text;
using System.Threading.Tasks;
using System.Web.Script.Serialization;
using System.Windows.Forms;

class Peer { public string id {get;set;} public string name {get;set;} public override string ToString(){return name+" · "+id.Substring(0,4);} }
class Job { public string id {get;set;} public string name {get;set;} public long size {get;set;} public string status {get;set;} public string sender {get;set;} public bool incoming {get;set;} }
class State { public Peer[] peers {get;set;} public Job[] jobs {get;set;} }
class Drop : Form {
 readonly Label address=new Label(), status=new Label();
 readonly ComboBox peers=new ComboBox(); readonly Button send=new Button();
 readonly JavaScriptSerializer json=new JavaScriptSerializer();
 readonly HttpClient http=new HttpClient(new HttpClientHandler{UseProxy=false,AllowAutoRedirect=false});
 readonly Dictionary<string,string> files=new Dictionary<string,string>();
 readonly HashSet<string> handled=new HashSet<string>();
 readonly Timer timer=new Timer(); Process server; bool busy;
 [STAThread] static void Main(){Application.EnableVisualStyles();Application.Run(new Drop());}
 public Drop(){
  Text="局域网互传 · Windows"; Width=620; Height=470; MinimumSize=new System.Drawing.Size(510,410);
  Font=new System.Drawing.Font("Microsoft YaHei UI",10); BackColor=System.Drawing.Color.FromArgb(241,247,244);
  send.FlatStyle=FlatStyle.Flat;send.BackColor=System.Drawing.Color.FromArgb(19,92,70);send.ForeColor=System.Drawing.Color.White;send.Padding=new Padding(8,3,8,3); StartPosition=FormStartPosition.CenterScreen;
  var layout=new FlowLayoutPanel{Dock=DockStyle.Fill,FlowDirection=FlowDirection.TopDown,WrapContents=false,Padding=new Padding(16),AutoScroll=true};
  Controls.Add(layout);
  layout.Controls.Add(new Label{Text="局域网互传",AutoSize=true,Font=new System.Drawing.Font(Font.FontFamily,22,System.Drawing.FontStyle.Bold),ForeColor=System.Drawing.Color.FromArgb(24,71,52)});
  layout.Controls.Add(new Label{Text="本机连接信息",AutoSize=true});address.BackColor=System.Drawing.Color.White;address.Padding=new Padding(10);status.Padding=new Padding(6);status.BackColor=System.Drawing.Color.FromArgb(216,235,225);
   address.AutoSize=true;address.Text="正在启动本机服务…";layout.Controls.Add(address);
  layout.Controls.Add(new Label{Text="接收设备",AutoSize=true});peers.DropDownStyle=ComboBoxStyle.DropDownList;peers.Width=380;layout.Controls.Add(peers);
  send.Text="选择文件并发送";send.AutoSize=true;layout.Controls.Add(send);send.Click+=async(s,e)=>await Offer();
  status.AutoSize=true;status.Text="等待连接";layout.Controls.Add(status);
  layout.Controls.Add(new Label{Text="可信局域网内明文传输。保持窗口打开，中断后需重新发送。",AutoSize=true});
  timer.Interval=1000;timer.Tick+=async(s,e)=>await Poll();
  Shown+=async(s,e)=>await StartHost();FormClosed+=(s,e)=>{timer.Stop();http.Dispose();if(server!=null&&!server.HasExited)server.Kill();};
 }
 async Task StartHost(){try{
  var root=AppDomain.CurrentDomain.BaseDirectory;
  var info=new ProcessStartInfo("node.exe","server.js"){WorkingDirectory=root,UseShellExecute=false,RedirectStandardOutput=true,RedirectStandardInput=true,CreateNoWindow=true,StandardOutputEncoding=Encoding.UTF8};
  server=Process.Start(info);string url=null,pin=null,line;
  while((line=await server.StandardOutput.ReadLineAsync())!=null){
   if(line.StartsWith("1 ")){var pick=Microsoft.VisualBasic.Interaction.InputBox("如有多个网卡，请输入局域网网卡序号。首选项："+line,"网卡","1");server.StandardInput.WriteLine(pick);}
   if(line.Contains("http://"))url=line.Substring(line.IndexOf("http://")).Trim();
   if(line.StartsWith("配对码 ")){pin=line.Substring(4).Trim();break;}
  }
  if(url==null||pin==null)throw new IOException("未取得地址，请检查网卡。");
  http.Timeout=System.Threading.Timeout.InfiniteTimeSpan;http.BaseAddress=new Uri(url);http.DefaultRequestHeaders.Add("Origin",url);
  await Post("/pair",new {name=Environment.MachineName+" · Windows",code=pin});
  address.Text="手机连接地址  "+url+"\n配对码  "+pin;timer.Start();await Poll();
 }catch(Exception ex){status.Text=ex.Message;}}
 async Task<string> Post(string route,object body){using(var data=new StringContent(json.Serialize(body),Encoding.UTF8,"application/json"))using(var res=await http.PostAsync(route,data)){res.EnsureSuccessStatusCode();return await res.Content.ReadAsStringAsync();}}
 async Task Offer(){try{var peer=peers.SelectedItem as Peer;if(peer==null)return;
  using(var dialog=new OpenFileDialog()){if(dialog.ShowDialog()!=DialogResult.OK)return;var f=new FileInfo(dialog.FileName);
  var id=json.Deserialize<string>(await Post("/offer",new {to=peer.id,name=f.Name,size=f.Length}));files[id]=f.FullName;status.Text="等待对方确认："+f.Name;}
 }catch(Exception ex){status.Text=ex.Message;}}
 async Task Poll(){if(busy)return;busy=true;try{
  var state=json.Deserialize<State>(await http.GetStringAsync("/state"));
  var old=peers.SelectedItem as Peer;if(!peers.Items.Cast<Peer>().Select(p=>p.id).SequenceEqual(state.peers.Select(p=>p.id))){
   peers.Items.Clear();peers.Items.AddRange(state.peers);if(state.peers.Length>0)peers.SelectedIndex=Math.Max(0,Array.FindIndex(state.peers,p=>old!=null&&p.id==old.id));}
  send.Enabled=state.peers.Length>0;
  if(state.peers.Length==0)status.Text="本机已在线。请在同一 Wi-Fi 的手机上输入上方地址和配对码。";
  else if(status.Text.StartsWith("本机已在线")||status.Text=="等待连接")status.Text="已发现在线设备";
  foreach(var job in state.jobs){
   if(job.incoming&&job.status=="pending"&&handled.Add(job.id)) Receive(job);
   if(!job.incoming&&job.status=="ready"&&files.ContainsKey(job.id)){string file=files[job.id];files.Remove(job.id);Upload(job,file);}
   if(job.status=="rejected"&&files.Remove(job.id))status.Text="对方已拒绝："+job.name;
  }
 }catch(Exception ex){status.Text=ex.Message;}finally{busy=false;}}
 async void Upload(Job j,string file){try{using(var f=File.OpenRead(file))using(var data=new StreamContent(f))using(var r=await http.PostAsync("/upload/"+j.id,data)){r.EnsureSuccessStatusCode();status.Text="已发送："+j.name;}}catch(Exception ex){status.Text=ex.Message;}}
 async void Receive(Job j){string tmp=null;try{
  if(MessageBox.Show(this,j.sender+" 请求发送 "+j.name+"（"+j.size+" 字节），接收吗？","接收请求",MessageBoxButtons.YesNo,MessageBoxIcon.Question,MessageBoxDefaultButton.Button2)!=DialogResult.Yes){await Post("/reject/"+j.id,new {});return;}
  using(var d=new SaveFileDialog{FileName=Path.GetFileName(j.name),Title="选择新文件位置",OverwritePrompt=true}){
   if(d.ShowDialog()!=DialogResult.OK||File.Exists(d.FileName)){await Post("/reject/"+j.id,new {});status.Text="已取消。请选择尚不存在的文件名。";return;}
   tmp=Path.Combine(Path.GetDirectoryName(d.FileName),"."+Guid.NewGuid()+".part");
   using(var req=new HttpRequestMessage(HttpMethod.Post,"/accept/"+j.id){Content=new ByteArrayContent(new byte[0])})
   using(var r=await http.SendAsync(req,HttpCompletionOption.ResponseHeadersRead)){r.EnsureSuccessStatusCode();using(var f=new FileStream(tmp,FileMode.CreateNew,FileAccess.Write,FileShare.None,81920,true)){using(var input=await r.Content.ReadAsStreamAsync()){byte[] buffer=new byte[65536];int count;long total=0;int previous=-1;while((count=await input.ReadAsync(buffer,0,buffer.Length))>0){await f.WriteAsync(buffer,0,count);total+=count;int percent=(int)(100.0*total/Math.Max(1,j.size));if(percent!=previous){status.Text="接收中  "+percent+"% · "+j.name;previous=percent;}}}if(f.Length!=j.size)throw new IOException("接收不完整");}}
   File.Move(tmp,d.FileName);tmp=null;status.Text="已保存："+d.FileName;
  }
 }catch(Exception ex){status.Text=ex.Message;}finally{if(tmp!=null&&File.Exists(tmp))File.Delete(tmp);}}
}