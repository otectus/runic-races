#!/usr/bin/env python3
"""Original pixel silhouettes for the established Runic Races icon and articulated-wing system.

Ability icons use the shared painted masters. Race portraits use the supplied
skin-head artwork in tools/art/race_icons; original procedural portraits are a fallback.
"""
from pathlib import Path
import argparse, json
from PIL import Image, ImageDraw
from generate_ability_icons import ability_icon
from expansion_content import RACES
from generate_wings import build_sheet as build_wing_sheet

REPO = Path(__file__).resolve().parent.parent
parser=argparse.ArgumentParser()
parser.add_argument('--output-root', type=Path, default=REPO)
args=parser.parse_args()
ROOT=args.output_root/'src/main/resources/assets/runic_races'
PALETTES={
 'colossan':('#656776','#CCA667','#F7E2B0'), 'auroran':('#BA737B','#EDC077','#FFF0D1'),
 'grove_elf':('#3E7557','#ABC479','#E6DAC0'), 'tide_elf':('#286C94','#69D2CA','#DDF6EE'),
 'astral_elf':('#6269A8','#B8A9EE','#EEF0F9'), 'mountain_one':('#566778','#A4BCC4','#E7DAD0'),
 'moss_one':('#526B48','#A8B861','#E2CD96'), 'crystal_one':('#665180','#B996DD','#E5D2FA'),
 'bovine':('#805039','#CF9B5E','#F3D9A4'), 'saurian':('#426D4F','#8FA765','#E6BC67'),
 'chelon':('#326E69','#95AF7A','#DEC18A'), 'zephyr':('#57979F','#AAE1D6','#F6FBF7'),
 'nightborn':('#5F3A58','#B0546B','#F0C4B5'), 'returned':('#595C7A','#A59CC4','#DCE0E3'),
 'wailer':('#6C628D','#B5AECF','#F1ECF6'), 'scaleheir':('#864440','#C59657','#E6D4A5'),
 'wyvernkin':('#61584B','#A59B67','#BAD884')}

def portrait(r):
 supplied=REPO/'tools/art/race_icons'/f"{r['id']}.png"
 if supplied.is_file():
  with Image.open(supplied) as image:
   return image.convert('RGBA').resize((64,64),Image.Resampling.LANCZOS)
 kind=r['id'];dark,mid,light=PALETTES[kind]
 im=Image.new('RGBA',(32,32));d=ImageDraw.Draw(im)
 d.polygon([(6,2),(25,2),(30,7),(30,24),(25,29),(6,29),(1,24),(1,7)],fill='#172331')
 d.line([(6,2),(25,2),(30,7)],fill=light,width=1)
 # Shoulders and family anatomy share a grammar, while head shapes remain individually authored.
 d.polygon([(5,27),(8,21),(14,19),(20,20),(25,23),(27,27)],fill=dark)
 heads={
 'colossan':[(9,8),(22,7),(24,15),(21,21),(12,22),(8,17)],
 'auroran':[(11,7),(21,7),(23,13),(20,21),(15,23),(10,18)],
 'grove_elf':[(10,7),(21,6),(23,12),(20,20),(15,23),(11,18)],
 'tide_elf':[(11,7),(21,8),(23,15),(19,22),(14,22),(10,16)],
 'astral_elf':[(12,6),(21,8),(23,14),(18,23),(13,20),(10,12)],
 'mountain_one':[(8,9),(22,8),(24,16),(21,23),(10,23),(7,16)],
 'moss_one':[(9,10),(22,10),(24,17),(20,24),(12,23),(8,18)],
 'crystal_one':[(12,7),(21,9),(24,16),(19,24),(11,22),(8,14)],
 'bovine':[(10,8),(22,8),(23,19),(19,24),(12,23),(8,17)],
 'saurian':[(9,9),(21,7),(25,13),(24,20),(17,23),(10,18)],
 'chelon':[(11,9),(20,8),(24,12),(23,18),(18,22),(12,20),(9,15)],
 'zephyr':[(13,6),(20,8),(22,14),(18,22),(12,19),(10,12)],
 'nightborn':[(11,7),(21,7),(23,14),(19,23),(13,21),(9,14)],
 'returned':[(10,8),(20,6),(23,13),(21,22),(12,23),(8,15)],
 'wailer':[(10,7),(21,7),(24,12),(21,21),(17,26),(11,21),(8,12)],
 'scaleheir':[(10,9),(18,6),(24,10),(26,17),(20,23),(12,21),(8,15)],
 'wyvernkin':[(12,8),(21,7),(25,13),(22,21),(17,23),(10,18)]}
 d.polygon(heads[kind],fill=mid)
 d.line([(11,11),(14,10)],fill=light,width=1);d.line([(19,10),(22,11)],fill=light)
 d.line([(12,14),(14,14)],fill='#192331');d.line([(19,14),(21,14)],fill='#192331')
 d.line([(15,20),(19,20)],fill=dark)
 if r['family']=='elven':
  d.polygon([(10,13),(5,9),(8,17),(12,17)],fill=light);d.polygon([(22,13),(28,9),(25,17),(21,17)],fill=light)
  d.polygon([(10,6),(19,4),(23,8),(22,11),(17,8),(10,12)],fill=dark)
 if r['family']=='dwarven':
  d.polygon([(9,17),(15,20),(20,18),(24,17),(23,24),(16,28),(9,24)],fill=dark)
  d.line([(12,21),(13,25)],fill=light);d.line([(19,21),(18,26)],fill=mid)
 if kind=='colossan': d.rectangle((8,7,22,10),fill=dark);d.line([(8,19),(11,22),(21,22)],fill=light,width=2)
 if kind=='auroran': d.ellipse((10,3,22,6),outline=light);d.line([(15,17),(17,17)],fill=light)
 if kind=='tide_elf': d.line([(9,10),(7,7),(13,9)],fill=light);d.line([(24,12),(27,15),(24,17)],fill=light)
 if kind=='astral_elf': d.polygon([(16,5),(17,8),(20,9),(17,10),(16,13),(15,10),(12,9),(15,8)],fill=light)
 if kind=='moss_one': d.polygon([(6,11),(8,6),(14,3),(21,4),(26,8),(27,11)],fill=dark);d.rectangle((12,6,14,7),fill=light);d.rectangle((21,8,23,9),fill=mid)
 if kind=='crystal_one': d.line([(18,8),(15,13),(18,16),(15,22)],fill=light)
 if kind=='bovine':
  d.line([(10,10),(6,8),(4,3)],fill=light,width=3);d.line([(22,10),(26,8),(28,3)],fill=light,width=3);d.ellipse((10,17,23,23),fill=dark);d.point((13,20),fill=light);d.point((20,20),fill=light)
 if kind=='saurian':
  d.polygon([(10,9),(9,4),(14,7),(17,3),(19,7),(23,5),(23,10)],fill=dark);d.line([(11,14),(15,12)],fill=light);d.line([(20,16),(25,16)],fill=dark)
 if kind=='chelon':
  d.ellipse((4,16,28,30),fill=dark);d.polygon([(13,22),(20,22),(23,26),(19,29),(12,28),(9,25)],fill=mid);d.line([(13,22),(10,18)],fill=light);d.line([(20,22),(24,18)],fill=light)
 if kind=='zephyr':
  d.line([(8,9),(4,7),(8,4),(22,4),(27,7)],fill=light,width=2);d.line([(5,20),(9,24),(24,25),(27,22)],fill=light);d.line([(15,20),(18,18)],fill=light)
 if kind=='nightborn':
  d.polygon([(8,24),(5,18),(12,20),(17,25),(23,20),(28,18),(26,27)],fill=dark);d.line([(14,18),(14,20)],fill=light);d.line([(20,18),(20,20)],fill=light)
 if kind=='returned': d.line([(16,7),(14,12),(17,16),(15,22)],fill=light);d.line([(11,24),(16,27),(23,24)],fill=light)
 if kind=='wailer':
  d.ellipse((14,17,20,23),fill=dark);d.line([(11,15),(13,19)],fill=light);d.line([(23,14),(22,18)],fill=light)
 if kind in ('scaleheir','wyvernkin'):
  d.polygon([(10,10),(6,3),(13,7)],fill=light);d.polygon([(20,8),(26,3),(24,12)],fill=light);d.line([(21,17),(26,16)],fill=dark)
  if kind=='wyvernkin': d.polygon([(5,26),(3,15),(10,21),(9,27)],fill=light);d.polygon([(25,26),(29,14),(24,20)],fill=dark)
 return im

def wing(kind):
 # The shared generator owns the geometry/UV contract for all ten winged races.
 return build_wing_sheet(kind)

for r in RACES:
 race=r['id'];active=r['powers'][0]
 for relative,im in [(f'textures/item/{race}.png',portrait(r).resize((64,64),Image.Resampling.NEAREST)),
                     (f'textures/gui/ability/{race}/{active}.png',ability_icon(f"{race}/{active}"))]:
  path=ROOT/relative;path.parent.mkdir(parents=True,exist_ok=True);im.save(path)
 model=ROOT/f'models/item/{race}_icon.json';model.parent.mkdir(parents=True,exist_ok=True)
 model.write_text(json.dumps({'parent':'minecraft:item/generated','textures':{'layer0':f'runic_races:item/{race}'}},indent=2)+'\n')
for race in ['zephyr','wyvernkin']:
 path=ROOT/f'textures/entity/{race}_wings.png';path.parent.mkdir(parents=True,exist_ok=True);wing(race).save(path)
# The flap has a separate air-ribbon icon, still part of Zephyr's one passive bundle.
ability_icon('zephyr/airborne_essence_flap').save(ROOT/'textures/gui/ability/zephyr/airborne_essence_flap.png')
sheet=Image.new('RGB',(6*160,3*130),'#101923');d=ImageDraw.Draw(sheet)
for i,r in enumerate(RACES):
 x=(i%6)*160;y=(i//6)*130;im=portrait(r).resize((80,80),Image.Resampling.NEAREST);sheet.paste(im,(x+6,y+8),im)
 icon=ability_icon(f"{r['id']}/{r['powers'][0]}").resize((48,48),Image.Resampling.LANCZOS);sheet.paste(icon,(x+100,y+24),icon)
 d.text((x+7,y+97),r['display'],fill='#E2E8EC')
preview=args.output_root/'build/art/expansion-contact-sheet.png';preview.parent.mkdir(parents=True,exist_ok=True);sheet.save(preview)
print('Generated 17 portraits, 18 ability icons, 17 models and two original wing sheets.')
