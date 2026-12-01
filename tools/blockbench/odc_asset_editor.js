/* OpenDataCenter Asset Editor 1.0.0 — desktop Blockbench 4.12+.
 * Standalone authoring tool; no Minecraft runtime dependency. */
(function () {
'use strict';
const fs = require('fs'), path = require('path'), crypto = require('crypto');
const dirs = ['north','south','east','west','up','down'];
const copy = v => JSON.parse(JSON.stringify(v));
const hash = b => crypto.createHash('sha256').update(b).digest('hex');
const read = f => JSON.parse(fs.readFileSync(f,'utf8'));
const exists = f => fs.existsSync(f);
const plus = (a,b) => a.map((v,i)=>v+b[i]);
const minus = (a,b) => a.map((v,i)=>v-b[i]);
const zero = [0,0,0];
function files(root, ext) {
  if (!exists(root)) return [];
  return fs.readdirSync(root,{withFileTypes:true}).flatMap(e=>{
    const p=path.join(root,e.name);
    return e.isDirectory()?files(p,ext):e.isFile()&&p.endsWith(ext)?[p]:[];
  }).sort();
}
function assets(dir) {
  for(const p of [dir,path.join(dir,'src/main/resources/assets'),path.join(dir,'assets'),path.dirname(dir)])
    if(exists(path.join(p,'odc','models'))&&exists(path.join(p,'odc','textures'))) return fs.realpathSync(p);
  throw Error('Выберите корень OpenDataCenter или папку assets.');
}
function resource(root,id,kind,namespace='minecraft') {
  const parts=id.includes(':')?id.split(':'):[namespace,id];
  if(parts.length!==2||!(/^[a-z0-9_.-]+$/).test(parts[0])||parts[0]==='.'||parts[0]==='..'||!parts.every(s=>/^[a-z0-9_./-]+$/.test(s)&&!s.split('/').includes('..')&&!s.startsWith('/'))) throw Error('Неверный resource ID: '+id);
  const [ns,name]=parts;
  return path.join(root,ns,kind,name+(kind==='models'?'.json':'.png'));
}
function resolveModel(root,file,seen=new Set()) {
  if(seen.has(file)) throw Error('Циклический parent: '+file);
  seen.add(file);
  const raw=read(file), p=raw.parent;
  let base={textures:{},elements:[],generated:false};
  if(p){
    if(/^(minecraft:)?(item\/generated|item\/handheld|builtin\/generated)$/.test(p)) base.generated=true;
    else if(/^(minecraft:)?block\/cube_all$/.test(p)) base.elements=[{from:[0,0,0],to:[16,16,16],faces:Object.fromEntries(dirs.map(d=>[d,{texture:'#all',uv:[0,0,16,16],cullface:d}]))}];
    else if(!/^(minecraft:)?(block\/block|builtin\/entity)$/.test(p)) {
      const parent=resource(root,p,'models');
      if(!exists(parent)) throw Error('Не найден parent: '+p);
      base=resolveModel(root,parent,seen);
    }
  }
  return {raw,textures:{...base.textures,...raw.textures},elements:raw.elements||base.elements,generated:base.generated&&!raw.elements,display:raw.display||base.display};
}
function textureID(ref,dict){
  const seen=new Set();
  while(typeof ref==='string'&&ref.startsWith('#')){
    if(seen.has(ref)) throw Error('Циклическая текстура '+ref);
    seen.add(ref);ref=dict[ref.slice(1)];
  }
  if(!ref) throw Error('Не определена текстура');
  return ref.includes(':')?ref:'minecraft:'+ref;
}
function uvDefault(e,d){
  const [x,y,z]=e.from,[X,Y,Z]=e.to;
  return {down:[x,16-Z,X,16-z],up:[x,z,X,Z],north:[16-X,16-Y,16-x,16-y],south:[x,16-Y,X,16-y],west:[z,16-Y,Z,16-y],east:[16-Z,16-Y,16-z,16-y]}[d];
}
function variants(root,id){
  const json=read(path.join(root,'odc/blockstates',id+'.json'));
  return Object.entries(json.variants||{}).map(([key,v])=>({state:Object.fromEntries(key.split(',').filter(x=>x.includes('=')).map(x=>x.split('='))),model:Array.isArray(v)?v[0]:v,weighted:Array.isArray(v)})).filter(x=>!x.state.facing||x.state.facing==='north');
}
function structures(root){
  const result=[];
  for(const f of files(path.join(root,'odc/blockstates'),'.json')){
    const id=path.basename(f,'.json');
    if(/_section_\d+$/.test(id)) continue;
    let rows=variants(root,id);
    const rack=/^(rack|rack_glass|test_rack)$/.test(id), tower=id==='telecom_tower', grid=/^(transformer|network_terminal)/.test(id), chiller=/chiller/.test(id);
    if(rack) rows=rows.filter(r=>r.state.part!=='0');
    if(tower) for(let y=3;y<5;y++){
      const section=path.join(root,'odc/blockstates',id+'_section_'+y+'.json');
      if(exists(section)) rows.push(...variants(root,id+'_section_'+y).filter(r=>r.state.quadrant==='0').map(r=>({...r,state:{...r.state,part:String(y)}})));
    }
    const sets=new Map();
    for(const r of rows){
      const s={...r.state};delete s.facing;delete s.quadrant;
      let offset;
      if(s.part!==undefined){const n=Number(s.part);offset=grid?[(n&1)*16,(n>>1)*16,0]:[0,(rack?n-1:n)*16,0];delete s.part;}
      else if(s.upper!==undefined){offset=chiller?[0,0,s.upper==='true'?16:0]:[0,s.upper==='true'?16:0,0];delete s.upper;}
      else if(s.rear!==undefined&&chiller){offset=[0,0,s.rear==='true'?16:0];delete s.rear;}
      else continue;
      const key=Object.keys(s).sort().map(k=>k+'='+s[k]).join(',');
      if(!sets.has(key))sets.set(key,[]);
      if(!r.model?.model||r.weighted||r.model.x||r.model.y||r.model.uvlock) continue;
      const modelID=r.model.model.includes(':')?r.model.model:'minecraft:'+r.model.model;
      const [ns,name]=modelID.split(':');
      const file=resource(root,ns+':'+(name.startsWith('block/')?name:'block/'+name),'models');
      if(exists(file)&&!name.endsWith('station_empty'))sets.get(key).push({file,offset});
    }
    for(const [state,parts] of sets) if(parts.length>1&&new Set(parts.map(p=>p.offset.join(','))).size===parts.length) result.push({name:id+(state?' | '+state:''),parts});
  }
  return result.sort((a,b)=>a.name.localeCompare(b.name));
}
function validElement(e){
  if([...e.from,...e.to].some(v=>!Number.isFinite(v)||v< -16-1e-6||v>32+1e-6)||e.from.some((v,i)=>v>e.to[i])) throw Error('Геометрия вне диапазона Java [-16;32] или отрицательный размер.');
  if(e.rotation&&(!['x','y','z'].includes(e.rotation.axis)||![-45,-22.5,0,22.5,45].includes(e.rotation.angle)||e.rotation.origin.some(v=>!Number.isFinite(v))))throw Error('Minecraft 1.12.2: поворот только по одной оси, 0/±22.5/±45°.');
  for(const f of Object.values(e.faces))if(!f.uv||f.uv.some(v=>!Number.isFinite(v))||![0,90,180,270].includes(f.rotation||0))throw Error('Некорректная UV-развёртка.');
  return e;
}
function rackPanel(id,ready){if(/^(switch_basic|switch_pro|switch_[248]p_\d+)$/.test(id)){const ports=id==='switch_basic'?4:id==='switch_pro'?8:Number(id[7]);return {units:1,panel:ports===2?'switch_panel_2port':ports===4?'switch_panel_1':'switch_panel_2',switch:true};}const m=/^chassis_(1|2|4)u(?:_(.+))?$/.exec(id);if(!m)throw Error('Неизвестный корпус '+id);return {units:+m[1],panel:m[2]?id+'_front'+(ready?'':'_empty'):'server_'+m[1]+(ready?'_ready':'_empty')};}
// Pure helpers are available to Node tests without launching Blockbench.
if(typeof Plugin==='undefined'){if(typeof module!=='undefined')module.exports={assets,files,resource,resolveModel,textureID,uvDefault,variants,structures,validElement,rackPanel};return;}
let root=localStorage.getItem('odc_asset_root')||'',vanilla=localStorage.getItem('odc_asset_vanilla')||'',actions=[],sessions=new WeakMap();
function fail(e){console.error('[ODC]',e);Blockbench.showMessageBox({title:'ODC Asset Editor',message:String(e.message||e)});}
function guard(fn){try{fn();}catch(e){fail(e);}}
function dialog(title,form,fn){new Dialog({id:'odc_'+Date.now(),title,width:600,form,onConfirm(v){this.hide();guard(()=>fn(v));}}).show();}
function pickRoot(){const p=Blockbench.pickDirectory({resource_id:'odc_repo',title:'Папка OpenDataCenter'});if(p){root=assets(p);localStorage.setItem('odc_asset_root',root);Blockbench.showQuickMessage('ODC: '+root,2500);}}
function pickVanilla(){const p=Blockbench.pickDirectory({resource_id:'odc_vanilla',title:'Распакованные ресурсы Minecraft 1.12.2'});if(!p)return;const found=[p,path.join(p,'assets'),path.dirname(p)].find(x=>exists(path.join(x,'minecraft','textures')));if(!found)throw Error('Нужна папка assets с подпапкой minecraft/textures.');vanilla=found;localStorage.setItem('odc_asset_vanilla',vanilla);}
function choose(title,items,fn){
  dialog(title,{query:{label:'Поиск (ID, например cpu, board, tower)',type:'text',value:''}},v=>{
    const q=v.query.toLowerCase().trim(), hits=items.filter(a=>a.name.toLowerCase().includes(q));
    if(!hits.length)throw Error('Ничего не найдено. Повторите поиск.');
    const opts=Object.fromEntries(hits.map((a,i)=>[String(i),a.name]));
    dialog(title+' — '+hits.length,{entry:{label:'Объект',type:'select',options:opts,value:'0'}},r=>fn(hits[Number(r.entry)]));
  });
}
function current(){if(!Project||!sessions.has(Project))throw Error('Откройте объект через ODC Asset Editor (в этой сессии Blockbench).');return sessions.get(Project);}
function newSession(name){if(newProject(Formats.free)===false)throw Error('Создание проекта отменено.');Project.name=name;Project.texture_width=16;Project.texture_height=16;Project.box_uv=false;const s={root,parts:[],textures:new Map(),warnings:new Set(),preview:new Set()};sessions.set(Project,s);return s;}
function loadTexture(s,id){
  if(s.textures.has(id))return s.textures.get(id).t;
  let file=resource(s.root,id,'textures');if(!exists(file)&&vanilla&&id.startsWith('minecraft:'))file=resource(vanilla,id,'textures');const data=exists(file)?fs.readFileSync(file):null;
  let t=new Texture({name:id.split('/').pop()+'.png',uv_width:16,uv_height:16});
  if(data)t.fromDataURL('data:image/png;base64,'+data.toString('base64'));
  else{const c=document.createElement('canvas');c.width=c.height=16;const x=c.getContext('2d');x.fillStyle='#ff00ff';x.fillRect(0,0,16,16);x.fillStyle='#161616';x.fillRect(0,0,8,8);x.fillRect(8,8,8,8);t.fromDataURL(c.toDataURL());s.warnings.add('Нет PNG: '+id);}
  t.add(false);t.uv_width=t.uv_height=16;t.saved=true;
  s.textures.set(id,{t,file,original:data?hash(data):null,writable:!!data&&id.startsWith('odc:')});return t;
}
function cube(s,group,e,dict,offset,name){
  const faces={};for(const d of dirs){const f=e.faces[d];faces[d]=f?{uv:copy(f.uv||uvDefault(e,d)),texture:loadTexture(s,textureID(f.texture,dict)).uuid,rotation:f.rotation||0,cullface:f.cullface||'',tint:f.tintindex??-1}:{texture:null,uv:[0,0,0,0]};}
  const rotation=[0,0,0];if(e.rotation)rotation['xyz'.indexOf(e.rotation.axis)]=e.rotation.angle;
  const c=new Cube({name,from:plus(e.from,offset),to:plus(e.to,offset),origin:plus(e.rotation?.origin||[8,8,8],offset),rotation,box_uv:false,autouv:0,shade:e.shade!==false,rescale:!!e.rotation?.rescale,faces}).addTo(group).init();
  return c;
}
function plane(s,id,offset=zero,name=id){const group=new Group({name}).init();s.preview.add(group);const dict={a:id};cube(s,group,{from:[0,0,7.5],to:[16,16,8.5],faces:{north:{texture:'#a',uv:[0,0,16,16]},south:{texture:'#a',uv:[0,0,16,16]}}},dict,offset,'Pixel canvas');}
function signature(group){return JSON.stringify(group.children.map(c=>[c.uuid,c.from,c.to,c.origin,c.rotation,c.box_uv,c.inflate,c.shade,c.rescale,c.faces&&dirs.map(d=>{const f=c.faces[d];return [f.texture,[...f.uv],f.rotation,f.cullface,f.tint];})]));}
function addModel(s,p){
  const m=resolveModel(s.root,p.file);const group=new Group({name:path.basename(p.file,'.json')}).init();
  const part={...p,group,m,original:hash(fs.readFileSync(p.file)),elementMap:new Map()};
  if(m.generated){s.preview.add(group);for(const [k,v] of Object.entries(m.textures).filter(([k])=>/^layer\d+$/.test(k)).sort()){
    const n=Number(k.slice(5));cube(s,group,{from:[0,0,7.5+n*.03],to:[16,16,8.5+n*.03],faces:{north:{texture:v,uv:[0,0,16,16]},south:{texture:v,uv:[0,0,16,16]}}},m.textures,p.offset,k);
  }}else{m.elements.forEach((e,i)=>{const c=cube(s,group,e,m.textures,p.offset,'Element '+(i+1));part.elementMap.set(c.uuid,e);});if(m.elements.length){part.baseline=signature(group);s.parts.push(part);}else s.preview.add(group);}
}
function finish(s){Canvas.updateAll();if(s.textures.size)[...s.textures.values()][0].t.select();if(s.warnings.size)Blockbench.showMessageBox({title:'ODC — отсутствующие ресурсы',message:[...s.warnings].join('\n')});}
function openEntry(type){if(!root)pickRoot();if(!root)return;root=assets(root);const base=path.join(root,'odc');let items=[];
  if(type==='structure')items=structures(root);
  else if(type==='texture')items=files(path.join(base,'textures'),'.png').map(file=>({name:path.relative(path.join(base,'textures'),file).replace(/\\/g,'/').slice(0,-4),file}));
  else items=files(path.join(base,'models',type),'.json').map(file=>({name:path.relative(path.join(base,'models',type),file).replace(/\\/g,'/').slice(0,-5),parts:[{file,offset:zero}]}));
  choose(type==='texture'?'Текстуры PNG':type==='structure'?'Целые конструкции':type==='item'?'Инвентарные модели':'Модели блоков',items,item=>{
    // Resolve before opening a new tab; keep original JSONs intact.
    if(item.parts)item.parts.forEach(p=>resolveModel(root,p.file));
    const s=newSession(item.name);if(type==='texture')plane(s,'odc:'+item.name);else item.parts.forEach(p=>addModel(s,p));finish(s);
  });
}
function rackPreview(){if(!root)pickRoot();if(!root)return;root=assets(root);dialog('Стойка — примерка корпусов',{glass:{label:'Стеклянная стойка',type:'checkbox',value:false},large:{label:'Высокая стойка (9U)',type:'checkbox',value:true},ready:{label:'Собранные серверы',type:'checkbox',value:true},door:{label:'Открыть стеклянную дверцу (предпросмотр)',type:'checkbox',value:false},slots:{label:'Снизу вверх: ID через запятую, - пустой слот (можно switch_basic)',type:'text',value:'chassis_1u,chassis_2u_compute,chassis_4u_gpu'}},v=>{
  const cap=v.large?9:4, entries=v.slots.split(',').map(x=>x.trim()).filter(Boolean);let used=0;const spec=entries.map(id=>{if(id==='-')return {units:1};if(!/^[a-z0-9_]+$/.test(id)||!exists(path.join(root,'odc/models/item',id+'.json')))throw Error('Нет модели предмета: '+id);return rackPanel(id,v.ready);});for(const e of spec)used+=e.units;if(spec.filter(e=>e.switch).length>1)throw Error('В стойке допускается один коммутатор.');if(used>cap)throw Error('Корпуса не помещаются: '+used+'/'+cap+'U');
  const prefix=v.glass?'rack_glass':'rack', base=path.join(root,'odc/models/block');const s=newSession('Rack preview '+cap+'U');
  for(const n of v.large?[1,2]:[0]){const file=path.join(base,prefix+'_'+n+'.json');if(exists(file)){addModel(s,{file,offset:[0,(v.large?n-1:0)*16,0]});}}
  const group=new Group({name:'Динамические корпуса — только предпросмотр'}).init();s.preview.add(group);let slot=0;const pitch=cap===9?1.875/9:.875/4;
  const box=(from,to,tex,faces=dirs,uv=[0,0,16,16])=>cube(s,group,{from:from.map(x=>x*16),to:to.map(x=>x*16),faces:Object.fromEntries(faces.map(d=>[d,{texture:'odc:blocks/'+tex,uv}]))},{},zero,tex);
  for(const e of spec){if(e.panel){const b=.0625+slot*pitch+.012,t=.0625+(slot+e.units)*pitch-.012,h=t-b;
    box([.125,b,.15],[.875,t,.90],'module_side',['east','west','up','down']);
    if(e.switch){box([.125,b,.15],[.875,t,.90],e.panel,['north']);box([.125,b,.90],[.875,t,.93],'switch_rear',['south']);}
    else{box([.1625,b,.115],[.8375,t,.15],e.panel,['north'],[.8,0,15.2,16]);box([.125,b,.09],[.1625,t,.115],e.panel,['north'],[0,0,.8,16]);box([.8375,b,.09],[.875,t,.115],e.panel,['north'],[15.2,0,16,16]);box([.125,b,.90],[.875,t,.93],'server_rear',['south']);box([.794,t-h*.27,.105],[.827,t-h*.10,.115],v.ready?'led_on':'led_off',['north']);box([.750,t-h*.27,.105],[.786,t-h*.10,.115],'led_off',['north']);}
  }slot+=e.units;}
  if(v.glass){const H=v.large?2:1, L=.10,R=.90,B=.065,T=H-B,Z=.038,E=.026, door=new Group({name:'Дверца — предпросмотр',origin:[L*16,0,Z*16],rotation:[0,v.door?90:0,0]}).init();s.preview.add(door);
    function dbox(l,b,r,t,tex,faces=dirs){return cube(s,door,{from:[l*16,b*16,(Z-.013)*16],to:[r*16,t*16,(Z+.013)*16],faces:Object.fromEntries(faces.map(d=>[d,{texture:'odc:blocks/'+tex,uv:[0,0,16,16]}]))},{},zero,tex);}
    dbox(L,B,L+E,T,'rack_frame');dbox(R-E,B,R,T,'rack_frame');dbox(L+E,B,R-E,B+E,'rack_frame');dbox(L+E,T-E,R-E,T,'rack_frame');dbox(L+E,B+E,R-E,T-E,'rack_window',['north','south']);
  }finish(s);
});}
function selectedTexture(){const s=current(), t=Texture.all.includes(Texture.selected)?Texture.selected:Texture.all.find(t=>t.selected);if(!t||![...s.textures.values()].some(e=>e.t===t))throw Error('Выберите исходную текстуру в панели Textures.');return t;}
function resize(){const t=selectedTexture();const entry=[...current().textures.values()].find(e=>e.t===t);if(!entry.writable)throw Error('Это внешний ресурс или отсутствующая текстура.');if(exists(entry.file+'.mcmeta'))throw Error('Анимированные PNG: сначала согласуйте размеры кадров в .mcmeta.');if(t.layers_enabled)throw Error('Сначала сведите слои текстуры.');dialog('Увеличение пиксельной текстуры',{factor:{label:'Масштаб без сглаживания',type:'select',options:{2:'×2',4:'×4',8:'×8'},value:'2'}},v=>{const n=Number(v.factor),src=t.canvas;if(!src||!src.width||src.width*n>4096||src.height*n>4096)throw Error('Текстура не загружена или слишком велика.');const c=document.createElement('canvas');c.width=src.width*n;c.height=src.height*n;const ctx=c.getContext('2d');ctx.imageSmoothingEnabled=false;ctx.drawImage(src,0,0,c.width,c.height);Undo.initEdit({textures:[t],bitmap:true});t.updateSource(c.toDataURL('image/png'));t.uv_width=t.uv_height=16;t.saved=false;Undo.finishEdit('ODC: увеличить текстуру');});}
function writable(s,file){const base=path.join(s.root,'odc'), f=fs.realpathSync(file);if(!f.startsWith(base+path.sep))throw Error('Запрещена запись вне assets/odc: '+file);return f;}
function saveFiles(s,changes){
  if(!changes.length){Blockbench.showQuickMessage('Нет файлов для записи.');return;}
  for(const c of changes){c.real=writable(s,c.file);if(hash(fs.readFileSync(c.real))!==c.original)throw Error('Файл изменился на диске. Откройте заново: '+c.file);}
  if(new Set(changes.map(c=>c.real)).size!==changes.length)throw Error('Один файл используется несколько раз. Откройте его отдельно.');
  dialog('Запись в исходники ODC',{info:{type:'info',text:'Файлов: '+changes.length+'. Исходники сохраняются с резервными копиями. Общие текстуры изменятся у всех использующих их моделей.'},confirm:{label:'Перезаписать выбранные исходники',type:'checkbox',value:false}},v=>{
    if(!v.confirm)return;
    for(const c of changes)if(hash(fs.readFileSync(c.real))!==c.original)throw Error('Файл изменился во время подтверждения: '+c.file);
    const repo=path.basename(path.dirname(s.root))==='resources'&&path.basename(path.dirname(path.dirname(s.root)))==='main'?path.resolve(s.root,'../../../..'):path.dirname(s.root);
    const backup=path.join(path.dirname(repo),'.odc-asset-backup',path.basename(repo),new Date().toISOString().replace(/[:.]/g,'-'));
    for(const c of changes){const b=path.join(backup,path.relative(s.root,c.real));fs.mkdirSync(path.dirname(b),{recursive:true});fs.copyFileSync(c.real,b);}
    for(const c of changes){const tmp=c.real+'.odc-'+crypto.randomBytes(6).toString('hex')+'.tmp';try{fs.writeFileSync(tmp,c.data,{flag:'wx'});fs.renameSync(tmp,c.real);}finally{if(exists(tmp))fs.unlinkSync(tmp);}c.done(hash(c.data));}
    Blockbench.showQuickMessage('ODC: сохранено '+changes.length+' файлов',3000);
  });
}
function saveTextures(){const s=current(), changes=[];for(const e of s.textures.values())if(e.writable&&Texture.all.includes(e.t)){if(e.t.error||!e.t.width||!e.t.height)throw Error('PNG ещё не загружен: '+e.file);const b=Buffer.from(e.t.getBase64().replace(/^data:image\/png;base64,/,''),'base64');if(b.subarray(0,8).toString('hex')!=='89504e470d0a1a0a')throw Error('Не удалось получить PNG: '+e.file);if(hash(b)!==e.original)changes.push({file:e.file,original:e.original,data:b,done:h=>{e.original=h;e.t.saved=true;}});}saveFiles(s,changes);}
function saveModels(){const s=current(),changes=[];if(Project.texture_width!==16||Project.texture_height!==16||[...s.textures.values()].some(e=>e.t.uv_width!==16||e.t.uv_height!==16))throw Error('Для JSON сохраните UV-сетку 16×16; физическое разрешение PNG можно увеличить отдельно.');if(!s.parts.length)throw Error('У объекта нет экспортируемой геометрии. Используйте сохранение PNG.');
  if(typeof Mesh!=='undefined'&&Mesh.all?.length)throw Error('Java 1.12.2 не поддерживает произвольные Mesh.');
  if(Cube.all.some(c=>!s.parts.some(p=>c.parent===p.group)&&!s.preview.has(c.parent)))throw Error('Новые кубы должны находиться непосредственно в группе исходной части.');
  for(const p of s.parts){if(!Group.all.includes(p.group)||p.group.parent!=='root'||p.group.rotation.some(v=>Math.abs(v)>1e-6))throw Error('Не удаляйте, не вкладывайте и не вращайте группы частей.');if(signature(p.group)===p.baseline)continue;const output=copy(p.m.raw);output.textures={...p.m.textures};output.elements=[];
    for(const c of p.group.children){if(!(c instanceof Cube)||c.box_uv||c.inflate)throw Error('Поддерживаются только обычные кубы с per-face UV, без inflate.');const prev=p.elementMap.get(c.uuid)||{};const e={...copy(prev),from:minus(c.from,p.offset),to:minus(c.to,p.offset),faces:{}};if(c.shade===false)e.shade=false;else delete e.shade;
      const axes=c.rotation.map((v,i)=>[v,i]).filter(([v])=>Math.abs(v)>1e-6);if(axes.length>1)throw Error('Поворот по нескольким осям не поддерживается.');if(axes.length||prev.rotation){const [angle,i]=axes[0]||[0,'xyz'.indexOf(prev.rotation?.axis||'y')];e.rotation={origin:minus(c.origin,p.offset),axis:'xyz'[i],angle,rescale:!!(c.rescale??prev.rotation?.rescale)};}else delete e.rotation;
      for(const d of dirs){const f=c.faces[d];if(f.texture===null||f.texture===false)continue;const match=[...s.textures.entries()].find(([,x])=>x.t.uuid===f.texture);if(!match)throw Error('Грань без исходной текстуры: '+c.name+' / '+d);const id=match[0];let key=Object.keys(output.textures).find(k=>{try{return textureID('#'+k,output.textures)===id;}catch{return false;}});if(!key){let i=0;while(('odc_tex_'+i) in output.textures)i++;key='odc_tex_'+i;output.textures[key]=id;}const face={...(prev.faces?.[d]||{}),texture:'#'+key,uv:[...f.uv]};if(f.rotation)face.rotation=f.rotation;else delete face.rotation;if(f.cullface)face.cullface=f.cullface;else delete face.cullface;if(f.tint>=0)face.tintindex=f.tint;else delete face.tintindex;e.faces[d]=face;}
      output.elements.push(validElement(e));
    }
    const b=Buffer.from(JSON.stringify(output,null,2)+'\n');changes.push({file:p.file,original:p.original,data:b,done:h=>{p.original=h;p.m.raw=output;p.m.textures=output.textures;p.baseline=signature(p.group);}});
  }saveFiles(s,changes);
}
Plugin.register('odc_asset_editor',{title:'OpenDataCenter Asset Editor',author:'OpenDataCenter',description:'Browse ODC models, whole structures and inventory sprites; paint and export to source assets.',version:'1.0.0',min_version:'4.12.0',variant:'desktop',icon:'dns',onload(){
  const defs=[['root','ODC: выбрать папку проекта',pickRoot],['vanilla','ODC: папка ванильных текстур (необязательно)',pickVanilla],['item','ODC: предметы и комплектующие',()=>openEntry('item')],['block','ODC: модели блоков',()=>openEntry('block')],['structure','ODC: целые конструкции',()=>openEntry('structure')],['texture','ODC: текстуры PNG',()=>openEntry('texture')],['rack','ODC: примерка серверов в стойке',rackPreview],['resize','ODC: увеличить выбранную текстуру',resize],['save_png','ODC: сохранить изменённые PNG',saveTextures],['save_json','ODC: экспорт геометрии JSON',saveModels]];
  for(const [id,name,fn] of defs){const a=new Action('odc_asset_'+id,{name,icon:'dns',click:()=>guard(fn)});actions.push(a);MenuBar.addAction(a,'file');}
},onunload(){actions.forEach(a=>a.delete());actions=[];}});
})();
