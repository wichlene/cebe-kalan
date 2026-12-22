// Sanal telefonda: kur, vardiya başlat, hareket et, haritayı aç, bitir.
import {execSync} from 'node:child_process';
import {mkdirSync} from 'node:fs';
const P='com.cebekalan.app.test',sh=c=>execSync(c,{encoding:'utf8',maxBuffer:5e7}).trim(),bek=ms=>new Promise(r=>setTimeout(r,ms));
mkdirSync('cikti',{recursive:true});
const foto=n=>sh(`adb exec-out screencap -p > cikti/${n}.png`);
let ws,no=0;const cev=new Map();
async function bagla(){
  for(let i=0;i<40;i++){try{
    const pid=sh(`adb shell pidof ${P}`);sh(`adb forward tcp:9333 localabstract:webview_devtools_remote_${pid}`);
    const l=await (await fetch('http://127.0.0.1:9333/json')).json(),h=l.find(x=>x.url.includes('appassets'));
    ws=new WebSocket(h.webSocketDebuggerUrl);await new Promise((r,e)=>{ws.onopen=r;ws.onerror=e});
    ws.onmessage=m=>{const d=JSON.parse(m.data);cev.get(d.id)?.(d)};return}catch{await bek(1500)}}
  throw Error('Sayfaya bağlanılamadı');
}
const js=async e=>{const id=++no,p=new Promise(r=>cev.set(id,r));ws.send(JSON.stringify({id,method:'Runtime.evaluate',params:{expression:e,returnByValue:true,userGesture:true}}));const d=await p;if(d.result.exceptionDetails)throw Error(e+': '+JSON.stringify(d.result.exceptionDetails));return d.result.result.value};
const bekle=(k,m)=>{console.log((k?'TAMAM ':'HATA  ')+m);if(!k)process.exitCode=1};
const tik=s=>js(`document.querySelector(${JSON.stringify(s)}).click()`);
try{
  sh('adb install -r app/build/outputs/apk/debug/app-debug.apk');
  for(const i of['ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','POST_NOTIFICATIONS'])try{sh(`adb shell pm grant ${P} android.permission.${i}`)}catch{}
  sh('adb shell settings put secure location_mode 3');sh('adb emu geo fix 29.0290 40.9900');
  const ac=()=>sh(`adb shell am start -W -n ${P}/com.cebekalan.app.MainActivity`);
  ac();await bagla();await bek(2000);foto('1-acilis');
  bekle(await js(`document.getElementById('net').textContent.includes('TL')`),'Uygulama açılıyor');
  await tik('#vard [data-v=basla]');await bek(500);foto('2-izin');await tik('#izinver');await bek(4000);
  bekle(JSON.parse(await js('Kabuk.takipDurum()')).acik,'Vardiya başladı');
  sh('adb shell input keyevent HOME');
  const yol=(a,b)=>{for(let i=0;i<14;i++){sh(`adb emu geo fix ${(29.029+a*i).toFixed(5)} ${(40.99+b*i).toFixed(5)}`);sh('sleep 4')}};
  yol(.0008,-.0005);ac();await bek(1500);
  let d=JSON.parse(await js('Kabuk.takipDurum()'));console.log(d);bekle(d.km>.5&&d.km<1.6,'Arka planda km sayıldı: '+d.km);
  await tik('nav [data-t=harita]');await bek(12000);foto('3-harita');
  console.log(sh(`adb logcat -d | grep -iE 'chromium|AndroidRuntime|Takip' | tail -25 || true`));
  bekle(await js(`!!document.querySelector('#map canvas')`),'Harita çizildi');
  await tik('#vard2 [data-v=bitir]');await bek(1500);foto('4-bitir');
  bekle(parseFloat((await js(`document.getElementById('f-km').value`)).replace(',','.'))>.5,'Km forma yazıldı');
  await js(`document.getElementById('f-kazanc').value='1500';document.querySelector('#f [type=submit]').click()`);await bek(800);foto('5-gun');
  sh(`adb shell am force-stop ${P}`);ac();await bagla();await bek(3000);await tik('nav [data-t=harita]');await bek(9000);foto('6-yeniden');
  bekle(await js(`!document.getElementById('huc').hidden`),'Rota kapat aç sonrası duruyor');
}catch(e){console.error(e);process.exitCode=1;try{foto('hata');console.log(sh(`adb logcat -d -t 300`))}catch{}}
// Görüntüler kayda da yazılır.
try{sh(`cd cikti && for f in *.png; do convert $f -resize 390x -quality 72 $f.jpg; done`);for(const f of sh('ls cikti/*.jpg').split('\n'))console.log('RESIM',f,sh(`base64 -w0 ${f}`))}catch(e){console.log(e.message)}
process.exit();
