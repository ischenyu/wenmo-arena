import { chromium } from 'playwright';
const B='http://127.0.0.1:8088';const exe='/root/.cache/ms-playwright/chromium-1255/chrome-linux-arm64/chrome';
async function login(p){await p.goto(B+'/login',{waitUntil:'networkidle'});await p.fill('#username','admin');await p.fill('#password','Wenmo@2026');await p.click('button[type=submit]');await p.waitForURL(B+'/',{timeout:15000});await p.waitForTimeout(1000)}
async function enterRoom(p){
  await p.getByRole('button',{name:'创建房间'}).first().click();
  await p.waitForTimeout(400);
  await p.locator('.modal').getByRole('button',{name:'创建房间'}).last().click();
  await p.waitForURL(/\/room\//,{timeout:15000});
  await p.waitForSelector('.voice-panel',{timeout:15000});
  await p.waitForFunction(()=>document.querySelectorAll('.voice-panel').length>0);
  await p.waitForTimeout(1000);
}
// Case 1: no microphone / permission denied -> listen-only voice
{
  const browser=await chromium.launch({executablePath:exe,headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});
  const ctx=await browser.newContext({viewport:{width:1280,height:900}});
  await ctx.addInitScript(()=>{Object.defineProperty(navigator,'mediaDevices',{configurable:true,value:{getUserMedia:()=>Promise.reject(new DOMException('Permission denied','NotAllowedError'))}})});
  const p=await ctx.newPage();const errs=[];p.on('pageerror',e=>errs.push(e.message));p.on('console',m=>{if(m.type()==='error')errs.push(m.text())});
  await login(p);await enterRoom(p);
  const btn=p.getByRole('button',{name:'开启语音'});console.log('voice button visible',await btn.isVisible());
  await btn.click();await p.waitForTimeout(1800);
  console.log('panel text', (await p.locator('.voice-panel').innerText()).replace(/\n/g,' | '));
  console.log('listen badge',await p.locator('.listen-badge').count());
  await p.screenshot({path:'/tmp/voice-listen.png',fullPage:true});
  console.log('errors',errs.slice(0,3));
  await browser.close();
}
// Case 2: fake microphone -> normal mic mode
{
  const browser=await chromium.launch({executablePath:exe,headless:true,args:['--no-sandbox','--disable-dev-shm-usage','--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream']});
  const ctx=await browser.newContext({viewport:{width:1280,height:900},permissions:['microphone']});
  const p=await ctx.newPage();const errs=[];p.on('pageerror',e=>errs.push(e.message));p.on('console',m=>{if(m.type()==='error')errs.push(m.text())});
  await login(p);await enterRoom(p);
  await p.getByRole('button',{name:'开启语音'}).click();await p.waitForTimeout(1800);
  console.log('mic panel', (await p.locator('.voice-panel').innerText()).replace(/\n/g,' | '));
  console.log('mic badge',await p.locator('.listen-badge').count());
  await p.screenshot({path:'/tmp/voice-mic.png',fullPage:true});
  console.log('errors mic',errs.slice(0,3));
  await browser.close();
}
