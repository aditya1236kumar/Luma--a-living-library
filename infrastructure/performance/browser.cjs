// Helper for the production Vite build. No user data or external network calls.
const fs = require('node:fs')
const path = require('node:path')
const http = require('node:http')
const {gzipSync} = require('node:zlib')
const {chromium} = require('../../.local/node_modules/playwright-core')
const root = path.resolve(process.argv[2])
const rows = Array.from({length:1200},(_,i)=>({
  workId:'OL'+(900001+i)+'W',title:'Benchmark '+i,author:'Fixture',year:2020,isbn:null,
  status:'FINISHED',percent:100,version:0,tags:['research'],shelfIds:[],rating:4
}))
const files = new Map()
for (const file of fs.readdirSync(root,{recursive:true})) {
  const src=path.join(root,file)
  if (!fs.statSync(src).isFile()) continue
  const type={'.html':'text/html','.js':'text/javascript','.css':'text/css','.json':'application/json',
    '.woff2':'font/woff2','.webp':'image/webp','.jpg':'image/jpeg','.svg':'image/svg+xml'}[path.extname(file)]
  const data=fs.readFileSync(src)
  const gzip=type?.includes('text')||type==='application/json'
  files.set('/'+file.replaceAll('\\','/'),{type,gzip,data:gzip?gzipSync(data):data})
}
let signedIn=false, requests
const server=http.createServer((req,res)=>{
  const url=new URL(req.url,'http://localhost')
  requests.push(url.pathname)
  if(url.pathname.startsWith('/api/')){
    const offset=Number(url.searchParams.get('page'))*100
    const data=url.pathname.endsWith('/auth/session')?
      {user:signedIn?{id:'fixture',displayName:'Reader',roles:['USER']}:null,google:false}:
      url.pathname.endsWith('/library')?(url.searchParams.get('editionsOnly')==='true'?[]:rows.slice(offset,offset+100)):{}
    res.setHeader('content-type','application/json')
    return res.end(JSON.stringify(data))
  }
  const file=files.get(url.pathname==='/'?'/index.html':url.pathname)
  if(!file?.type){res.writeHead(404); return res.end()}
  res.setHeader('content-type',file.type)
  if(file.gzip)res.setHeader('content-encoding','gzip')
  res.end(file.data)
})
async function run(){
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve))
  const origin='http://127.0.0.1:'+server.address().port
  const browser=await chromium.launch({channel:'chrome',headless:true})
  const runs=[]
  try{
    for(let i=0;i<6;i++){
      signedIn=i===5
      requests=[]
      const page=await browser.newPage({viewport:{width:1366,height:768}})
      await page.route('**/*',route=>route.request().url().startsWith(origin+'/')?route.continue():route.abort())
      await page.addInitScript(()=>{
        let lcp=null,cls=0,start=-Infinity,last=0,windowSum=0,maxEvent=null
        new PerformanceObserver(list=>{for(const entry of list.getEntries())lcp=entry.startTime}).observe({type:'largest-contentful-paint',buffered:true})
        new PerformanceObserver(list=>{
          for(const entry of list.getEntries()){
            if(entry.hadRecentInput)continue
            if(entry.startTime-last>1000 || entry.startTime-start>5000){windowSum=0;start=entry.startTime}
            last=entry.startTime
            windowSum+=entry.value
            cls=Math.max(cls,windowSum)
          }
        }).observe({type:'layout-shift',buffered:true})
        new PerformanceObserver(list=>{for(const e of list.getEntries())if(e.interactionId)maxEvent=Math.max(maxEvent??0,e.duration)}).observe({type:'event',durationThreshold:16})
        window.read=()=>({lcp,cls,maxEvent,fcp:performance.getEntriesByName('first-contentful-paint')[0]?.startTime})
      })
      await page.goto(origin)
      await page.locator('.book-card').first().waitFor()
      await page.waitForLoadState('networkidle')
      await page.waitForTimeout(500)
      const input=page.getByRole('searchbox')
      await input.click()
      await input.pressSequentially('Dune',{delay:50})
      await input.press('Escape')
      await page.waitForTimeout(300)
      const scripts=requests.filter(x=>x.endsWith('.js'))
      runs.push({signedIn,...await page.evaluate(()=>window.read()),
          jsGzip:scripts.reduce((sum,k)=>sum+files.get(k).data.length,0),
          covers:requests.filter(k=>k.startsWith('/covers/')).length,
          libraryRequests:requests.filter(k=>k.endsWith('/library')).length})
      await page.close()
    }
    const output=JSON.stringify({chrome:browser.version(),runs},null,2)
    fs.writeFileSync(process.argv[3],output+'\n')
    console.log(output)
  }finally{await browser.close()}
}
run().catch(e=>{console.error(e);process.exitCode=1}).finally(()=>server.close())
