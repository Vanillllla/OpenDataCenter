"""Dependency-free structural checks for generated Minecraft resource files."""
from pathlib import Path
import json,struct,itertools,re
root=Path(__file__).resolve().parents[1]/'src/main/resources/assets/odc'
def read(p):return json.loads(p.read_text(encoding='utf8'))
checks=0
def check(ok,msg):
    global checks
    checks+=1
    if not ok: raise AssertionError(msg)
for f in root.rglob('*.json'):read(f)
for f in root.rglob('*.mcmeta'):read(f)
blocks={'parcel_locker','repair_bench','laptop','rack','rack_glass','test_rack','workbench','computer','creative_battery','data_cable','power_cable','power_relay','raised_floor','wall_panel','radio_station','satellite_station','fiber_cable','network_terminal','network_terminal_t2','network_terminal_t3','telecom_tower','transformer_t1','transformer_t2','transformer_t3','liquid_pipe','liquid_chiller_t1','liquid_chiller_t2','liquid_chiller_t3'}
items={'crypto_key','laptop','precision_chip','liquid_manifold','pool_configurator','starter_guide'}
identities=read(root.parents[1]/'odc/balance/hardware-identities.json')
items.update(row['id'].split(':',1)[1] for row in identities)
balance=root.parents[1]/'odc/balance/default/infrastructure'
items.update(read(root.parents[1]/'odc/balance/repair-templates.json')['spares'])
items.update('repair_'+k for k in ('meter','iron','heater','air','mechanic','cleaner'))
for catalog_file in ('chassis.json','switches.json','patch_cables.json'):
    items.update(row['id'].split(':',1)[1] for row in read(balance/catalog_file))
check(set(p.stem for p in (root/'models/item').glob('*.json')) == blocks|items|{name+'_ready' for name in items if name.startswith('chassis_')},'item model registry')
cursors=root/'textures/gui/repair_cursors.png'
check(cursors.is_file(),'repair tool cursor atlas')
for f in root.rglob('*.png'):
    b=f.read_bytes();check(b[:8]==b'\x89PNG\r\n\x1a\n',f'PNG header {f.name}')
    w,h=struct.unpack('>II',b[16:24])
    if f==cursors:
        check((w,h)==(6*32,32),'six horizontal 32px tool cursors')
    else:
        check(w in (16,32,64) and h%w==0 and h<=64,f'texture resolution {f.name}')
    meta=f.with_name(f.name+'.mcmeta')
    if h>w:
        check(meta.exists(),f'animation metadata {f.name}');anim=read(meta)['animation'];check(all(isinstance(i,int) and 0<=i<h//w for i in anim['frames']),f'animation frames {f.name}')
    else:check(not meta.exists(),f'unexpected animation metadata {f.name}')
def model_ref(name):
    if name.startswith('odc:'):
        local=name.split(':',1)[1];local=local if '/' in local else 'block/'+local
        check((root/'models'/f'{local}.json').exists(),f'missing model {name}')
def tex_ref(name):
    if name.startswith('odc:blocks/icon_low/'):
        original=root/'textures/blocks'/f'{name.rsplit("/",1)[1]}.png'
        check(original.exists(),f'missing low-detail texture source {name}')
        w,h=struct.unpack('>II',original.read_bytes()[16:24])
        check(w==h and w in (16,32,64),f'low-detail source must be square {name}')
    elif name.startswith('odc:'):check((root/'textures'/f'{name[4:]}.png').exists(),f'missing texture {name}')
for f in (root/'models').rglob('*.json'):
    m=read(f);model_ref(m.get('parent',''));textures=m.get('textures',{})
    for t in textures.values():tex_ref(t)
    for override in m.get('overrides',[]):model_ref(override['model'])
    for e in m.get('elements',[]):
        check(all(-16<=a<b<=32 for a,b in zip(e['from'],e['to'])),f'cuboid bounds {f.name}')
        for face,info in e['faces'].items():
            tex=info['texture'];check(not tex.startswith('#') or tex[1:] in textures,f'undefined model texture {f.name}:{tex}')
            check(len(info.get('uv',[]))==4 and all(0<=v<=16 for v in info['uv']),f'UV bounds {f.name}')
for f in (root/'blockstates').glob('*.json'):
    data=read(f)
    for variant in data.get('variants',{}).values():model_ref(variant['model'])
    for part in data.get('multipart',[]):model_ref(part['apply']['model'])
for name in ('rack','rack_glass'):
    data=read(root/'blockstates'/f'{name}.json')['variants']
    check(set(data)=={f'facing={f},part={r}' for f in ('north','east','south','west') for r in range(3)},'rack state coverage')
    for role in range(3):
        model=read(root/'models/block'/f'{name}_{role}.json');els=model['elements']
        if role==1:check(not any('up' in e['faces'] and e['to'][1]==16 for e in els),'no top seam faces')
        if role==2:check(not any('down' in e['faces'] and e['from'][1]==0 for e in els),'no bottom seam faces')
for name in ('data_cable','power_cable','power_relay','fiber_cable'):
    data=read(root/'blockstates'/f'{name}.json')['variants']
    props=sorted(('down','up','north','south','west','east','active'))
    for bits in itertools.product(('true','false'),repeat=7):
        key=','.join(f'{p}={b}' for p,b in zip(props,bits));check(key in data,f'cable state {name} {key}')
        m=read(root/'models/block'/(data[key]['model'][4:]+'.json'))
        for face,axis,side in [('down',1,0),('up',1,16),('north',2,0),('south',2,16),('west',0,0),('east',0,16)]:
            ends=[e for e in m['elements'] if face in e['faces'] and e['from' if side==0 else 'to'][axis]==side]
            connected=bits[props.index(face)]=='true'
            check(len(ends)==int(connected),f'exactly one cap per connected end {name}:{key}:{face}')
            if connected:
                end=ends[0];cap=end['faces'][face]
                check(all(end['from'][j]==6 and end['to'][j]==10 for j in range(3) if j!=axis),f'cap covers entire cable cross section {name}:{face}')
                check(cap['texture']=='#'+('power' if name=='power_relay' else name.split('_')[0])+'_cap' and 'cullface' not in cap,f'visible textured cable end {name}:{face}')
for name in ('computer','creative_battery'):
    data=read(root/'blockstates'/f'{name}.json')['variants'];expected={f'active={a},facing={f}'+(f',upper={u}' if name=='computer' else '') for a in ('true','false') for f in ('north','east','south','west') for u in ('false','true')};expected={k+',usb='+v for k in expected for v in ('false','true')} if name=='computer' else expected;check(set(data)==expected,f'machine states {name}')
# Active screen textures must be used only by powered model variants.
for name in ('computer_upper','network_terminal','network_terminal_t2','network_terminal_t3'):
    parts=('',) if name=='computer_upper' else ('_p2','_p3')
    for part in parts:
        for active in ('on','off'):
            m=read(root/'models/block'/f'{name}_{active}{part}.json')
            front=[m['textures'][e['faces']['north']['texture'][1:]] for e in m['elements'] if 'north' in e['faces'] and e['faces']['north']['texture'].startswith('#') and ('screen' in e['faces']['north']['texture'])]
            expected='odc:blocks/'+(('terminal_screen_'+active) if name=='computer_upper' else ('net_cabinet_screen' if active=='on' else 'transformer_case_dark'))
            check(front==[expected],'screen front state '+name+part+active)
# Cabinet: four actual cells, only two separate rear connector faces.
for name in ('network_terminal','network_terminal_t2','network_terminal_t3'):
    tier=1 if name=='network_terminal' else int(name[-1])
    variants=read(root/'blockstates'/f'{name}.json')['variants']
    check(set(variants)=={f'active={a},facing={f},part={p}' for a in ('true','false') for f in ('north','east','south','west') for p in range(4)},'cabinet states '+name)
    for active in ('false','true'):
        for part in range(4):
            suffix=f'_p{part}' if part else ''
            model=name+('_on' if active=='true' else '_off')+suffix
            m=read(root/'models/block'/f'{model}.json')
            check(all(0<=v<=16 for e in m['elements'] for k in ('from','to') for v in e[k]),'cabinet segment bounds')
            check(m['textures']['trim']==f'odc:blocks/transformer_trim_t{tier}','cabinet tier trim')
            ports=[(face,e['to'][2],v['texture']) for e in m['elements'] for face,v in e['faces'].items() if v['texture'] in ('#fiber','#power')]
            check(ports==([('south',16,'#fiber')] if part==0 else [('south',16,'#power')] if part==1 else []),'cabinet rear ports')
            for rotation,direction in enumerate(('north','east','south','west')):
                variant=variants[f'active={active},facing={direction},part={part}']
                check(variant['model']=='odc:'+model and variant['y']==90*rotation,'cabinet variant')
    check(read(root/'models/item'/f'{name}.json')['parent']==f'odc:block/{name}_item','cabinet item')
    item=read(root/'models/block'/f'{name}_item.json')
    check(all(0<=v<=16 for e in item['elements'] for k in ('from','to') for v in e[k]),'cabinet inventory bounds')
    check(max(e['to'][1] for e in item['elements'])==16,'cabinet full height')
# Stations have one logical base and explicit, separate power/fiber socket faces.
for name,height in (('radio_station',2),('satellite_station',2),('telecom_tower',5)):
    variants=read(root/'blockstates'/f'{name}.json')['variants']
    check(set(variants)=={f'active={a},facing={f},part={p}' for a in ('true','false') for f in ('north','east','south','west') for p in range(3)},'station state coverage '+name)
    for part in range(height):
        on=read(root/'models/block'/f'{name}_{part}_on.json')
        off=read(root/'models/block'/f'{name}_{part}_off.json')
        check(on['elements']==off['elements'],'station state geometry '+name)
        ports=[(face,e['from'][0] if face=='west' else e['to'][2],value['texture']) for e in on['elements'] for face,value in e['faces'].items() if value['texture'] in ('#fiber','#power')]
        check(sorted(ports)==([('south',16,'#power'),('west',0,'#fiber')] if part==0 else []),'station exclusive sockets '+name)
        if part<3:
            for i,f in enumerate(('north','east','south','west')):
                for a,suffix in (('true','on'),('false','off')):
                    check(variants[f'active={a},facing={f},part={part}']=={'model':f'odc:{name}_{part}_{suffix}','y':i*90},'station variant '+name)
    check(read(root/'models/item'/f'{name}.json')['parent']==f'odc:block/{name}_item','full station item '+name)
for level in range(5):
    variants=read(root/'blockstates'/f'telecom_tower_section_{level}.json')['variants']
    check(set(variants)=={f'active={a},facing={f},quadrant={q}' for a in ('true','false') for f in ('north','east','south','west') for q in range(4)},'tower structural state coverage')
    for a,suffix in (('true','on'),('false','off')):
        for f in ('north','east','south','west'):
            for q in range(4):
                expected=f'odc:telecom_tower_{level}_{suffix}' if q==0 and level>=3 else 'odc:station_empty'
                check(variants[f'active={a},facing={f},quadrant={q}']['model']==expected,'tower section model')
# The workbench is empty in inventory and has exactly one model for each case size and rotation.
bench=read(root/'blockstates/workbench.json')['variants']
check(set(bench)=={f'chassis={i},facing={f}' for i in range(4) for f in ('north','east','south','west')},'workbench state coverage')
base=read(root/'models/block/workbench_empty.json')['elements']
heights=[]
for i,u in enumerate((1,2,4),1):
    name=f'workbench_{u}u'
    check(all(bench[f'chassis={i},facing={f}']['model']==f'odc:{name}' for f in ('north','east','south','west')),'workbench model routing')
    elements=read(root/'models/block'/f'{name}.json')['elements']
    check(elements[:len(base)]==base,'workbench base preserved')
    extra=elements[len(base):];check(len(extra)==3 and all(e['from'][1]==11 and e['to'][1]<=16 for e in extra),'case rests on mat')
    heights.append(max(e['to'][1] for e in extra))
check(heights==sorted(set(heights)),'distinct case heights')
# Geometric regression: no positive-area coplanar faces in redesigned axis-aligned meshes.
# Rotated elements are checked separately by their bounding data, not by this plane test.
mesh_count=0;quad_count=0;max_cable=0
for p in (root/'models/block').glob('*.json'):
    if not p.stem.startswith(('rack_','fiber_cable_','data_cable_','power_cable_','power_relay_','computer_','radio_station_','satellite_station_','workbench_','liquid_chiller_')):continue
    mesh_count+=1;m=read(p);planes={};quad_count+=sum(len(e['faces']) for e in m['elements'])
    if p.stem.startswith(('fiber_cable_','data_cable_','power_cable_')):max_cable=max(max_cable,sum(len(e['faces']) for e in m['elements']))
    for e in m['elements']:
        if 'rotation' in e:continue
        for f in e['faces']:
            axis,sign={'down':(1,0),'up':(1,1),'north':(2,0),'south':(2,1),'west':(0,0),'east':(0,1)}[f];pos=e['to' if sign else 'from'][axis];k=(axis,pos);rest=[j for j in range(3) if j!=axis];rect=tuple((e['from'][j],e['to'][j]) for j in rest)
            for old in planes.get(k,[]):check(not all(min(a[1],b[1])-max(a[0],b[0])>1e-8 for a,b in zip(rect,old)),f'coplanar overlap {p.stem} {f} {pos}')
            planes.setdefault(k,[]).append(rect)
check(max_cable<=30,'cable quad budget including six end faces')
print(f'Geometry: {mesh_count} meshes, {quad_count} authored faces, max {max_cable} quads per cable; no positive-area coplanar axis-aligned overlaps.')
for u in (1,2,4):
    for state in ('ready','empty'):tex_ref(f'odc:blocks/server_{u}_{state}')
for name in ('coolant_supply','coolant_return','chassis_1u_compact_front','chassis_1u_compute_front','chassis_2u_compact_front','chassis_2u_compute_front','chassis_4u_storage_front','chassis_4u_gpu_front','switch_panel_1','switch_panel_2','switch_panel_2port','led_on','led_off','rack_window','led_activity','module_side','patch_cable_mesh','patch_cable_mesh_t1','patch_cable_mesh_t3','patch_plug_mesh'):tex_ref('odc:blocks/'+name)
# The switch PNG socket spans two centered pixels; inspect exact colors via optional Pillow test separately.
check(not (root/'textures/blocks/patch_up.png').exists() and not (root/'textures/blocks/patch_down.png').exists(),'legacy flat patch sprites removed')
recipe_files=sorted((root/'recipes').rglob('*.json'))
check([p.relative_to(root/'recipes').as_posix() for p in recipe_files]==['laptop.json','parcel_locker.json','starter_guide.json'],'ODC laptop, parcel locker and guide recipes')
laptop_recipe=read(recipe_files[0])
check(laptop_recipe=={"type": "minecraft:crafting_shaped","pattern": ["GGG","IDI","BBB"],"key": {"G": {"item": "minecraft:glass_pane"},"I": {"item": "minecraft:iron_block"},"D": {"item": "minecraft:diamond"},"B": {"item": "minecraft:stone_button"}},"result": {"item": "odc:laptop","count": 1}},'exact vanilla laptop recipe')
check(read(root/'recipes/starter_guide.json')=={'type':'minecraft:crafting_shaped','pattern':['B'],'key':{'B':{'item':'minecraft:book'}},'result':{'item':'odc:starter_guide','count':1}},'guide replacement recipe')
recipes=set()
for f in recipe_files:
    data=read(f);pattern=data['pattern'];key=data['key'];check(len(pattern)<=3 and len(set(map(len,pattern)))==1 and len(pattern[0])<=3,f'recipe dimensions {f.name}')
    check(set(''.join(pattern).replace(' ',''))==set(key),f'recipe key mapping {f.name}')
    canonical=tuple(tuple(key[c]['item'] if c!=' ' else '' for c in row) for row in pattern);mirror=tuple(tuple(reversed(row)) for row in canonical);signature=min(canonical,mirror)
    check(signature not in recipes,f'duplicate recipe {f.name}');recipes.add(signature)
    for item in [v['item'] for v in key.values()]+[data['result']['item']]:
        if item.startswith('odc:'):check(item[4:] in blocks|items,f'unknown recipe item {item}')
check(not (root/'recipes/creative_battery.json').exists(),'creative battery must be creative-only')
langs=[]
for lang in ('en_us','ru_ru'):
    entries=dict(line.split('=',1) for line in (root/'lang'/f'{lang}.lang').read_text(encoding='utf8').splitlines() if line)
    check(all(f'tile.odc.{b}.name' in entries for b in blocks),f'block translations {lang}');check(all(f'item.odc.{i}.name' in entries for i in items),f'item translations {lang}');langs.append(entries)
check(set(langs[0])==set(langs[1]),'EN/RU translation parity')
for lang in langs:
    guide_pages=[lang[f'gui.odc.starter_guide.page.{i}'] for i in range(1,6)]
    check(all(0<len(p.replace('\\n','\n'))<=200 for p in guide_pages),'five short guide pages')
    check('G G G\\nI D I\\nB B B' in guide_pages[1],'guide matches laptop recipe pattern')
    check(len(lang['item.odc.starter_guide.name'])<=32,'vanilla book title limit')
check(read(root/'models/item/starter_guide.json')['textures']['layer0']=='minecraft:items/book_written','guide book texture')
check(langs[0].get('tooltip.odc.precision_chip.useless')=='A useless item you can buy.' and langs[1].get('tooltip.odc.precision_chip.useless')=='Бесполезный предмет, который вы можете купить.','precision chip legacy tooltip')
for role in range(3):
    elements=read(root/'models/block'/f'rack_glass_{role}.json')['elements']
    check(not any(e['from'][0]>=13 and e['to'][0]<=13.75 and e['from'][2]<.16 and e['to'][2]<=.15 for e in elements),'glass rack handle rendered dynamically')
for name in sorted(i for i in items if i.startswith('switch_')):
    model=read(root/'models/item'/f'{name}.json')
    parents=set()
    while 'gui' not in model.get('display', {}) and model.get('parent', '').startswith('odc:'):
        parent=model['parent']
        check(parent not in parents, f'cyclic model parent {name}')
        parents.add(parent)
        model=read(root/'models'/(parent[4:]+'.json'))
    check(model.get('display',{}).get('gui',{}).get('scale')==[0.72,0.72,0.72],f'compact switch inventory icon {name}')
check(all('tooltip.odc.board.onboard_nic' in lang for lang in langs),'onboard NIC tooltip translations')
print(f'PASS: {checks} resource checks; {len(blocks)} block types; {len(items)} item types; {len(recipes)} recipes; {sum(1 for _ in root.rglob("*.png"))} PNG textures; 24 rack frame variants; 512 cable/relay states.')

for tier in range(1,4):
    name=f'transformer_t{tier}'
    models=[]
    for part in range(4):
        suffix=f'_p{part}' if part else ''
        on=read(root/'models/block'/f'{name}_on{suffix}.json');off=read(root/'models/block'/f'{name}_off{suffix}.json')
        models.append(on)
        check(on['elements']==off['elements'],f'transformer state geometry {tier}:{part}')
        check(all(0<=v<=16 for e in on['elements'] for key in ('from','to') for v in e[key]),f'transformer cell bounds {tier}:{part}')
        check(on['textures']['trim']==f'odc:blocks/transformer_trim_t{tier}',f'tier accent {tier}')
        port_faces=[(face,e['from'],e['to'],v['texture']) for e in on['elements'] for face,v in e['faces'].items() if v['texture'] in ('#input','#output')]
        if part==0:check(len(port_faces)==1 and port_faces[0][0]=='west' and port_faces[0][1][0]==0 and port_faces[0][3]=='#input','input only lower left end')
        elif part==1:check(len(port_faces)==1 and port_faces[0][0]=='east' and port_faces[0][2][0]==16 and port_faces[0][3]=='#output','output only lower right end')
        else:check(not port_faces,'upper cells have no ports')
        if part>=2:check(max(e['to'][1] for e in on['elements'])==8,'upper model is half block')
    check(sum(len(m['elements']) for m in models)>40,'transformer detailed geometry')
    check(read(root/'models/item'/f'{name}.json')['parent']==f'odc:block/{name}_item',f'transformer inventory {tier}')
    item=read(root/'models/block'/f'{name}_item.json')
    check(all(0<=v<=16 for e in item['elements'] for key in ('from','to') for v in e[key]),'inventory geometry bounds')
print('PASS: transformer model and state checks')

# Rear openings and decorative PDU. World geometry is rendered from the master TE.
for name in ('rack','rack_glass'):
    for role in ('0','1','2','item'):
        model=read(root/'models/block'/f'{name}_{role}.json')
        els=model['elements']
        check(not any(e['from'][0]<=1.5 and e['to'][0]>=14.5 and e['from'][2]>=15 and e['to'][2]<=16 and e['to'][1]-e['from'][1]>=14 for e in els),'open rear '+name+role)
        check('rack_back' not in model['textures'],'unused rear texture '+name+role)
        if role=='item':
            check(sum(e['faces'].get('north',{}).get('texture')=='#pdu_rail' for e in els)==1,'one inventory PDU '+name)
            check(sum(e['faces'].get('north',{}).get('texture')=='#pdu_socket' for e in els)==4,'four inventory sockets '+name)
        else:
            check(not any('pdu_rail' in x for x in model['textures']),'world PDU not duplicated '+name+role)
for name in ('pdu_rail','pdu_socket','power_plug','power_lead','psu_rear','psu_blank','server_rear','switch_rear'):
    tex_ref('odc:blocks/'+name)
print('PASS: open rack backs and PDU assets')

# Open rear: interior panels must meet the rear rim at z=16, not stop at z=15.
for name in ('rack','rack_glass'):
    for role in ('0','1','2','item'):
        els=read(root/'models/block'/f'{name}_{role}.json')['elements']
        def inner_face(direction, axis, edge):
            return [e for e in els if direction in e['faces'] and e['from'][2]<=0.5
                    and e['to' if direction in ('east','up') else 'from'][axis]==edge
                    and e['faces'][direction]['texture'] in ('#rack_side','#rack_frame')
                    and e['to'][2]>=15]
        for direction,axis,edge in [('east',0,1.5),('west',0,14.5)]:
            faces=inner_face(direction,axis,edge)
            check(len(faces)==1 and faces[0]['to'][2]==16, f'{name}_{role} rear {direction} seam')
        for direction,y,needed in [('up',1,role!='2'),('down',15,role!='1')]:
            faces=[e for e in inner_face(direction,1,y) if e['from'][0]==1.5 and e['to'][0]==14.5]
            check(len(faces)==int(needed) and all(e['to'][2]==16 for e in faces),f'{name}_{role} rear {direction} seam')
for name in ('computer_lower_off','computer_lower_on','computer_item'):
    els=read(root/'models/block'/f'{name}.json')['elements']
    check(sum(e['from']==[2,15.9375,2] and e['to']==[14,16,3] and
              e['faces'].get('up',{}).get('texture')=='#rack_frame' for e in els)==1,
          f'{name} keyboard recess seam')
print('PASS: rear rack interior and terminal keyboard seam coverage')


for tier in range(1,4):
    name=f'transformer_t{tier}'
    variants=read(root/'blockstates'/f'{name}.json')['variants']
    check(set(variants)=={f'facing={f},indicator={i},part={p}' for f in ('north','east','south','west') for i in range(4) for p in range(4)},'transformer indicator coverage')
    states=('off','armed','on','tripped')
    colors=('off','off','green','red')
    for i,state in enumerate(states):
        for part in range(4):
            suffix=f'_p{part}' if part else ''
            model=read(root/'models/block'/f'{name}_{state}{suffix}.json')
            check(model['textures']['lamp']==f'odc:blocks/power_lamp_{colors[i]}','transformer lamp texture')
            for rotation,direction in enumerate(('north','east','south','west')):
                variant=variants[f'facing={direction},indicator={i},part={part}']
                check(variant['model']==f'odc:{name}_{state}{suffix}' and variant['y']==90*rotation,'transformer model selection')
for color in ('off','green','red'):tex_ref('odc:blocks/power_lamp_'+color)
print('PASS: three-state power indicator assets')

# Provisional liquid infrastructure model coverage.
pipe=read(root/'blockstates/liquid_pipe.json')['multipart']
directions={'down':(1,0),'up':(1,1),'north':(2,0),'south':(2,1),'west':(0,0),'east':(0,1)}
check(len(pipe)==13 and {tuple(p['when'].items())[0] for p in pipe[1:]}=={(d,value) for d in directions for value in ('true','false')},'liquid pipe arms and conditional end caps')
parts={tuple(p['when'].items())[0]:p['apply']['model'] for p in pipe[1:]}
center=read(root/'models/block/liquid_pipe_center.json')['elements']
def pipe_mesh(name):
    return read(root/'models/block'/(name.split(':')[1]+'.json'))['elements']
def pipe_planes(elements):
    planes={}
    for e in elements:
        for face in e['faces']:
            axis,sign=directions[face]
            p=e['to' if sign else 'from'][axis]
            other=[i for i in range(3) if i!=axis]
            rect=tuple((e['from'][i],e['to'][i]) for i in other)
            key=(axis,p)
            for old in planes.get(key,[]):
                check(not all(min(a[1],b[1])-max(a[0],b[0])>1e-8 for a,b in zip(rect,old)),'pipe coplanar overlap')
            planes.setdefault(key,[]).append(rect)
    return planes
for direction,(axis,sign) in directions.items():
    arm=pipe_mesh(parts[direction,'true']);cap=pipe_mesh(parts[direction,'false'])
    check(len(arm)==15 and len(cap)==3,'rounded pipe cross-section with three outer cap faces')
    outer=[e for e in arm if direction in e['faces']]
    check(len(outer)==3,'three outer cap pieces')
    for e,original in zip(outer,cap):
        check(e['to' if sign else 'from'][axis]==(16 if sign else 0),'pipe outer cap at block boundary')
        check(all(e['from'][i]==original['from'][i] and e['to'][i]==original['to'][i] for i in range(3) if i!=axis),'pipe cap covers original rounded cross section')
        check(e['faces']==original['faces'] and 'cullface' not in e['faces'][direction],'pipe cap preserves metal texture and remains visible')
    check(all(next(d for d,(a,v) in directions.items() if a==axis and v!=sign) not in e['faces'] for e in arm),'no internal arm caps')
    check(any(e['to' if sign else 'from'][axis]==(16 if sign else 0) for e in arm),'pipe reaches adjacent block')
    check(all(list(e['faces'])==[direction] for e in cap),'disconnected end closure')
# Check every possible corner, straight line and junction, with no duplicate surfaces.
for connected in itertools.product(('true','false'),repeat=6):
    elements=center+[e for d,state in zip(directions,connected) for e in pipe_mesh(parts[d,state])]
    check(len(elements)<=114,'pipe face budget including outer caps')
    pipe_planes(elements)
check(read(root/'models/item/liquid_pipe.json')['parent']=='odc:block/liquid_pipe_item','straight pipe inventory model')
for tier in range(1,4):
    name=f'liquid_chiller_t{tier}'
    variants=read(root/'blockstates'/f'{name}.json')['variants']
    check(set(variants)=={f'active={a},facing={d},upper={u}' for a in ('true','false') for d in ('north','east','south','west') for u in ('false','true')},'chiller states')
    for active in ('false','true'):
        for rear in ('false','true'):
            model=name+('_on' if active=='true' else '_off')+('_rear' if rear=='true' else '')
            m=read(root/'models/block'/f'{model}.json')
            check(all(0<=v<=16 for e in m['elements'] for k in ('from','to') for v in e[k]),'chiller segment bounds')
            check(m['textures']['trim']==f'odc:blocks/transformer_trim_t{tier}','chiller tier accent')
            check(m['textures']['fan']=='odc:blocks/chiller_fan_'+('spin' if active=='true' else 'static'),'fan powered animation')
            ports=[(face,e['from'][2]) for e in m['elements'] for face,v in e['faces'].items() if v['texture']=='#port']
            check(ports==([('north',0)] if rear=='false' else []),'one liquid port')
            check(sum(1 for e in m['elements'] for v in e['faces'].values() if v['texture']=='#fan')==1,'one fan per cell')
            for rotation,direction in enumerate(('north','east','south','west')):
                variant=variants[f'active={active},facing={direction},upper={rear}']
                check(variant['model']=='odc:'+model and variant['y']==90*rotation,'chiller model selection')
    check(read(root/'models/item'/f'{name}.json')['parent']==f'odc:block/{name}_item','chiller inventory')
    item=read(root/'models/block'/f'{name}_item.json')
    check(item['textures']['fan']=='odc:blocks/chiller_fan_static','inventory fan stationary')
    check(sum(1 for e in item['elements'] for v in e['faces'].values() if v['texture']=='#fan')==2,'inventory both fans')
animation=read(root/'textures/blocks/chiller_fan_spin.png.mcmeta')['animation']
check(animation['frames']==[0,1,2,3] and animation['frametime']==2 and not animation.get('interpolate'),'four discrete fan frames')
check(struct.unpack('>II',(root/'textures/blocks/chiller_fan_spin.png').read_bytes()[16:24])==(16,64),'four-frame vertical atlas')
print('PASS: liquid infrastructure assets')

# Test rack aliases the normal model and cannot be crafted.
check(read(root/'blockstates/test_rack.json')==read(root/'blockstates/rack.json'),'test rack state aliases')
check(read(root/'models/item/test_rack.json')==read(root/'models/item/rack.json'),'test rack item alias')
check(not (root/'recipes/test_rack.json').exists(),'creative-only test rack')

# GUI models use one closed cuboid and generated low-resolution art.
for name in ('module_1u','module_2u','module_4u','module_switch_2p','module_switch_4p','module_switch_8p'):
    m=read(root/'models/block'/f'{name}.json')
    check(len(m['elements'])==1 and len(m['elements'][0]['faces'])==6,'simplified 3D icon '+name)
    check(all(m['textures'][k].startswith('odc:blocks/icon_low/') for k in ('front','side','lid','rear')),'low-detail texture routing '+name)
for name in sorted(items):
    if name.startswith('chassis_'):
        for suffix in ('','_ready'):
            m=read(root/'models/item'/f'{name}{suffix}.json')
            check(m['textures']['front'].startswith('odc:blocks/icon_low/'),'chassis icon front '+name+suffix)

# Portable laptop: real cuboids, original textures and survival recipe.
laptop=read(root/'models/item/laptop.json')
check(laptop.get('parent')=='block/block' and len(laptop['elements'])>=3,'laptop cuboid model')
check({'gui','ground','firstperson_righthand','firstperson_lefthand','thirdperson_righthand','thirdperson_lefthand','fixed'} <= set(laptop['display']),'laptop display transforms')
check(any(e['faces'].get('north',{}).get('texture')=='#screen' for e in laptop['elements']),'laptop screen face')
check(any(e['faces'].get('up',{}).get('texture')=='#keyboard' for e in laptop['elements']),'laptop keyboard face')
check(read(root/'recipes/laptop.json')['result']['item']=='odc:laptop','laptop recipe output')
check(all('gui.odc.omazon.catalog' in lang and 'gui.odc.laptop.home' in lang for lang in langs),'laptop GUI translations')
print('PASS: laptop model, recipe and localization')

# Placed laptop must preserve every original face/UV and scale uniformly.
placed=read(root/'models/block/laptop.json')
check(placed['textures']==laptop['textures'],'same laptop textures')
check(len(placed['elements'])==len(laptop['elements']),'same laptop cuboids')
for src,dst in zip(laptop['elements'],placed['elements']):
    check(src['faces']==dst['faces'],'laptop faces and UV preserved')
    for key in ('from','to'):
        expected=[8+(src[key][0]-8)*.8,(src[key][1]-2)*.8,8+(src[key][2]-8)*.8]
        check(all(abs(a-b)<1e-8 for a,b in zip(expected,dst[key])),'uniform laptop geometry')
check(set(read(root/'blockstates/laptop.json')['variants'])=={'facing='+f+',usb='+v for f in ('north','east','south','west') for v in ('false','true')},'laptop four orientations')
print('PASS: placed laptop geometry and facing')

# Crypto Key remains an item; active indicator is a model override only.
key=read(root/'models/item/crypto_key.json')
active=read(root/'models/block/crypto_key_active.json')
check(key['overrides']==[{'predicate':{'odc:activated':1},'model':'odc:block/crypto_key_active'}],'key active override')
check(len(key['elements'])==len(active['elements'])==4,'key cuboid geometry')
check(all(e['from']==a['from'] and e['to']==a['to'] for e,a in zip(key['elements'],active['elements'])),'key state preserves geometry')
check(not (root/'recipes/crypto_key.json').exists(),'key market-only')
check(all(all('tooltip.odc.crypto_key.'+k in lang for k in ('empty','pending','active','invalid','address')) for lang in langs),'key localization')
print('PASS: Crypto Key model and localization')

for name in ('laptop','computer_lower_off','computer_lower_on'):
    original=read(root/'models/block'/f'{name}.json')
    empty=read(root/'models/block'/f'{name}_usb_empty.json')
    connected=read(root/'models/block'/f'{name}_usb_connected.json')
    check(empty['elements'][:len(original['elements'])]==original['elements'],'USB preserves base '+name)
    check(connected['elements'][:len(empty['elements'])]==empty['elements'],'USB preserves socket '+name)
    check(len(connected['elements'])==len(empty['elements'])+3,'USB inserted key '+name)
    check(connected['textures']['usb_led']=='odc:blocks/power_lamp_green','USB emissive lens '+name)
    check('usb_led' not in empty['textures'],'unoccupied USB is unlit '+name)
    inserted=connected['elements'][-3:]
    check(all(f['texture']=='#usb_key' for e in inserted[:2] for f in e['faces'].values()),'ordinary key body '+name)
    check(all(f['texture']=='#usb_led' for f in inserted[2]['faces'].values()),'only USB lens glows '+name)
    dims=[tuple(round(e['to'][i]-e['from'][i],4) for i in range(3)) for e in inserted]
    if name=='laptop': usb_dims=[(z,y,x) for x,y,z in dims]
    else: check(dims==usb_dims,'matching physical USB dimensions '+name)
    check(all(0<=v<=16 for e in inserted for k in ('from','to') for v in e[k]),'USB stays inside block '+name)
print('PASS: USB model variants, equal geometry and emissive lens')

# Offline manual: validate content independently from the renderer.
manual=read(root/'guide/index.json')['articles']
ids=[a['id'] for a in manual]
check(len(ids)==len(set(ids)) and len(ids)>=35,'manual unique article IDs')
types=set()
def manual_key(key):
    check(all('gui.odc.manual.'+key in lang for lang in langs),'manual localized key '+key)
for article in manual:
    manual_key(article['category']);manual_key(article['title'])
    for block in article['blocks']:
        kind=block['type'];types.add(kind)
        check(kind in {'text','heading','note','link','recipe','table','diagram'},'known manual block')
        if kind in {'text','heading','note','link'}:manual_key(block['text'])
        if kind=='link':check(block['target'] in ids,'manual link target')
        if kind in {'recipe','diagram'}:
            check(len(block['items'])==9 if kind=='recipe' else 2<=len(block['items'])<=4,'manual item grid size')
            for item in block['items']+([block['result']] if kind=='recipe' else []):
                if item.startswith('odc:'):check(item[4:] in blocks|items,'manual item exists '+item)
        if kind=='recipe':
            expected=[laptop_recipe['key'][c]['item'] for row in laptop_recipe['pattern'] for c in row]
            check(block['items']==expected and block['result']==laptop_recipe['result']['item'],'manual laptop recipe matches game')
        if kind=='table':
            check(all(len(row)==2 for row in block['rows']),'manual table columns')
            for row in block['rows']:
                for key in row:manual_key(key)
check(types=={'text','heading','note','link','recipe','table','diagram'},'all manual block types')
print('PASS: offline manual articles, links, item IDs, recipe and translations')

# Every chapter must be represented, all pages must have body content and no
# article may be unreachable through the manual's cross-links.
required_chapters={'category.start','category.hardware','category.network','category.power','category.cooling','category.dataos','category.tasks','category.economy','category.offline','category.help'}
check({a['category'] for a in manual}==required_chapters,'manual chapter coverage')
by_id={a['id']:a for a in manual}
check({'welcome','first_center','assembly','uplinks','transformers','liquid','allocation','contracts','mining','services','wallet','crypto','exchange','market','configurator','offline','troubleshooting'}<=set(by_id),'manual essential pages')
for article in manual:
    check(any(b['type']=='text' for b in article['blocks']),'manual article body '+article['id'])
    check(any(b['type']=='link' for b in article['blocks']),'manual article cross-links '+article['id'])
    for block in article['blocks']:
        keys=([block['text']] if 'text' in block else [])+[key for row in block.get('rows',[]) for key in row]
        for key in keys:
            check(all(lang['gui.odc.manual.'+key].strip() for lang in langs),'nonempty manual translation '+key)
# The contents sidebar provides direct access to every page; cross-links must
# also connect all pages to the introductory reading path.
visited=set()
pending=['welcome']
while pending:
    page=pending.pop()
    if page in visited:continue
    visited.add(page)
    pending.extend(b['target'] for b in by_id[page]['blocks'] if b['type']=='link')
check(visited==set(by_id),'all manual pages reachable from introduction')
print('PASS: full manual chapter coverage and navigation')
