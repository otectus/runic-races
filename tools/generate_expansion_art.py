#!/usr/bin/env python3
"""Original portraits/models for the 27 expansion + heritage races and 10 heritage ability icon pairs.

Single-writer asset ownership (RR-002):
- tools/generate_icons.py: 37 original portraits + item models (read-only baseline unless --import-originals)
- tools/generate_ability_icons.py: 60 master-backed ability icon pairs (64px + 16px) + pixel pack badge
- tools/generate_expansion_art.py: 27 expansion/heritage portraits + item models + 10 heritage ability icon pairs
- tools/generate_wings.py: all 10 articulated wing atlases
"""
from pathlib import Path
import argparse, json
from PIL import Image, ImageDraw
from generate_ability_icons import MASTERS, ability_icon, quantize_pixel_icon
from expansion_content import RACES

REPO = Path(__file__).resolve().parent.parent
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--output-root', type=Path, default=REPO)
parser.add_argument('--heritages-only', action='store_true')
parser.add_argument('--preview', action='store_true',
                    help='Also write disposable build/art/expansion-contact-sheet.png preview.')
args = parser.parse_args()
ROOT=args.output_root/'src/main/resources/assets/runic_races'
PIXEL_ABILITY_ROOT=args.output_root/'src/main/resources/builtin_packs/pixel_abilities/assets/runic_races/textures/gui/ability'

HERITAGE_RACES = [
 dict(id='bloodtusk', family='orcish', display='Bloodtusk', powers=('savage_cleave',)),
 dict(id='ashmaw', family='orcish', display='Ashmaw', powers=('cinder_slam',)),
 dict(id='grimseer', family='orcish', display='Grimseer', powers=('ancestral_drums',)),
 dict(id='direfang', family='orcish', display='Direfang', powers=('harriers_lunge',)),
 dict(id='craghide', family='orcish', display='Craghide', powers=('warlords_bastion',)),
 dict(id='sparkfinger', family='goblinoid', display='Sparkfinger', powers=('rigged_charge',)),
 dict(id='gloomskulk', family='goblinoid', display='Gloomskulk', powers=('smoke_skitter',)),
 dict(id='mirecap', family='goblinoid', display='Mirecap', powers=('noxious_flask',)),
 dict(id='goldtooth', family='goblinoid', display='Goldtooth', powers=('plunderers_gambit',)),
 dict(id='hobgoblin', family='goblinoid', display='Hobgoblin', powers=('cohort_command',)),
]

PALETTES={
 'colossan':('#656776','#CCA667','#F7E2B0'), 'auroran':('#BA737B','#EDC077','#FFF0D1'),
 'grove_elf':('#3E7557','#ABC479','#E6DAC0'), 'tide_elf':('#286C94','#69D2CA','#DDF6EE'),
 'astral_elf':('#6269A8','#B8A9EE','#EEF0F9'), 'mountain_one':('#566778','#A4BCC4','#E7DAD0'),
 'moss_one':('#526B48','#A8B861','#E2CD96'), 'crystal_one':('#665180','#B996DD','#E5D2FA'),
 'bovine':('#805039','#CF9B5E','#F3D9A4'), 'saurian':('#426D4F','#8FA765','#E6BC67'),
 'chelon':('#326E69','#95AF7A','#DEC18A'), 'zephyr':('#57979F','#AAE1D6','#F6FBF7'),
 'nightborn':('#5F3A58','#B0546B','#F0C4B5'), 'returned':('#595C7A','#A59CC4','#DCE0E3'),
 'wailer':('#6C628D','#B5AECF','#F1ECF6'), 'scaleheir':('#864440','#C59657','#E6D4A5'),
 'wyvernkin':('#61584B','#A59B67','#BAD884'),
 'bloodtusk':('#394820','#5E7438','#C83228'), 'ashmaw':('#222024','#3C3A3E','#F06A24'),
 'grimseer':('#3F4C3B','#687A62','#52D1B8'), 'direfang':('#564B24','#8A7B42','#E6D8B5'),
 'craghide':('#374033','#5E6B58','#B88A44'),
 'sparkfinger':('#49621B','#7FA632','#D99B26'), 'gloomskulk':('#3A4631','#6A7D5B','#F2B632'),
 'mirecap':('#335227','#5E8C4A','#9D68D4'), 'goldtooth':('#526E1C','#8DB838','#F5C842'),
 'hobgoblin':('#6E331B','#B85D34','#E8B838')}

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
 'wyvernkin':[(12,8),(21,7),(25,13),(22,21),(17,23),(10,18)],
 'bloodtusk':[(8,8),(23,8),(25,15),(23,23),(9,23),(7,15)],
 'ashmaw':[(8,7),(24,7),(26,16),(22,24),(10,24),(6,16)],
 'grimseer':[(10,7),(22,7),(24,14),(21,22),(11,22),(8,14)],
 'direfang':[(10,7),(22,7),(24,14),(21,22),(12,23),(8,15)],
 'craghide':[(7,7),(25,7),(26,16),(23,24),(9,24),(6,16)],
 'sparkfinger':[(10,9),(22,9),(23,16),(19,22),(13,22),(9,16)],
 'gloomskulk':[(10,9),(22,9),(23,16),(18,22),(14,22),(9,16)],
 'mirecap':[(10,9),(22,9),(23,16),(19,22),(13,22),(9,16)],
 'goldtooth':[(10,9),(22,9),(23,16),(20,22),(12,22),(9,16)],
 'hobgoblin':[(9,7),(23,7),(24,15),(21,23),(11,23),(8,15)]}
 d.polygon(heads[kind],fill=mid)
 d.line([(11,11),(14,10)],fill=light,width=1);d.line([(19,10),(22,11)],fill=light)
 d.line([(12,14),(14,14)],fill='#192331');d.line([(19,14),(21,14)],fill='#192331')
 d.line([(15,20),(19,20)],fill=dark)
 if r['family']=='orcish':
  # Heavy furrowed brow ridge and broad squared jaw + jutting lower tusks.
  d.rectangle((8,9,24,11),fill=dark)
  d.line([(10,22),(22,22)],fill=dark,width=2)
  tusk_col = '#E8DFCA'
  d.polygon([(10,21),(11,16),(13,20)],fill=tusk_col)
  d.polygon([(22,21),(21,16),(19,20)],fill=tusk_col)
  if kind=='bloodtusk':
   d.line([(11,15),(21,15)],fill=light,width=2)
   d.point((11,16),fill=light);d.point((21,16),fill=light)
   d.point((12,14),fill='#F2A22C');d.point((20,14),fill='#F2A22C')
  elif kind=='ashmaw':
   d.line([(9,11),(12,14)],fill=light);d.line([(23,11),(20,14)],fill=light)
   d.line([(10,16),(12,16)],fill='#8D96A0');d.line([(20,16),(22,16)],fill='#8D96A0')
  elif kind=='grimseer':
   d.polygon([(12,11),(20,11),(19,17),(13,17)],fill='#D8E4DC')
   d.point((12,14),fill=light);d.point((20,14),fill=light)
   d.point((11,19),fill='#D4AF37');d.point((21,19),fill='#D4AF37')
  elif kind=='direfang':
   d.polygon([(14,4),(18,4),(17,9),(15,9)],fill='#2B2418')
   d.polygon([(9,21),(10,14),(13,20)],fill=light)
   d.polygon([(23,21),(22,14),(19,20)],fill=light)
  elif kind=='craghide':
   d.line([(9,11),(13,19)],fill='#C8D0C2')
   d.line([(10,19),(13,19)],fill=light);d.line([(19,19),(22,19)],fill=light)
 if r['family']=='goblinoid':
  if kind=='hobgoblin':
   # Swept-back martial ears, topknot, iron nose-guard, yellow eyes.
   d.polygon([(9,12),(4,8),(6,15),(10,15)],fill=mid)
   d.polygon([(23,12),(28,8),(26,15),(22,15)],fill=mid)
   d.polygon([(14,3),(18,3),(17,8),(15,8)],fill='#2A1A14')
   d.rectangle((15,12,17,17),fill='#8C99A6')
   d.point((12,14),fill=light);d.point((20,14),fill=light)
  else:
   # Wide lateral notched goblin ears and sharp nose.
   d.polygon([(10,13),(3,11),(6,17),(10,16)],fill=mid)
   d.polygon([(22,13),(29,11),(26,17),(22,16)],fill=mid)
   d.polygon([(15,14),(17,14),(16,18)],fill=dark)
   if kind=='sparkfinger':
    d.rectangle((9,9,23,11),fill=light)
    d.rectangle((11,9,14,12),fill='#69C9FF');d.rectangle((18,9,21,12),fill='#69C9FF')
    d.rectangle((14,15,18,17),fill='#2A2A2E')
   elif kind=='gloomskulk':
    d.polygon([(10,12),(2,8),(5,17),(10,16)],fill=mid)
    d.polygon([(22,12),(30,8),(27,17),(22,16)],fill=mid)
    d.line([(11,14),(13,14)],fill=light);d.line([(19,14),(21,14)],fill=light)
   elif kind=='mirecap':
    d.polygon([(10,13),(4,15),(6,19),(10,17)],fill=mid)
    d.polygon([(22,13),(28,15),(26,19),(22,17)],fill=mid)
    d.point((11,17),fill='#B8E26B');d.point((21,17),fill='#B8E26B');d.point((12,19),fill='#B8E26B')
    d.line([(14,20),(18,20)],fill=light)
   elif kind=='goldtooth':
    d.ellipse((4,15,7,18),outline=light);d.ellipse((25,15,28,18),outline=light)
    d.line([(18,19),(18,21)],fill=light,width=2)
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

def heritage_ability_icon(race, active, family):
 master = MASTERS / f"{race}/{active}.webp"
 if master.is_file():
  return ability_icon(f"{race}/{active}")
 im = Image.new('RGBA', (64, 64), (18, 16, 20, 255))
 d = ImageDraw.Draw(im)
 if family == 'orcish':
  bg, frame, rim = (34, 22, 16, 255), (99, 50, 16, 255), (216, 122, 46, 255)
 else:
  bg, frame, rim = (22, 28, 16, 255), (71, 89, 20, 255), (168, 207, 56, 255)
 d.rectangle((2, 2, 61, 61), fill=bg, outline=frame, width=3)
 d.rectangle((5, 5, 58, 58), outline=rim, width=2)
 if race == 'bloodtusk':
  d.arc((10, 14, 54, 54), 200, 350, fill=(200, 50, 40, 255), width=6)
  d.polygon([(18, 48), (44, 14), (52, 22), (24, 50)], fill=(195, 202, 210, 255))
  d.line([(14, 52), (22, 44)], fill=(120, 74, 38, 255), width=4)
 elif race == 'ashmaw':
  d.ellipse((14, 38, 50, 54), outline=(240, 106, 36, 255), width=3)
  d.rectangle((22, 14, 42, 36), fill=(68, 66, 74, 255), outline=(240, 106, 36, 255), width=2)
  d.line([(26, 24), (36, 30), (30, 36)], fill=(255, 165, 60, 255), width=2)
 elif race == 'grimseer':
  d.ellipse((16, 18, 48, 46), fill=(116, 78, 48, 255), outline=(216, 228, 220, 255), width=3)
  d.arc((12, 12, 52, 52), 20, 160, fill=(82, 209, 184, 255), width=3)
  d.line([(26, 28), (38, 28), (32, 38), (26, 28)], fill=(216, 122, 46, 255), width=2)
 elif race == 'direfang':
  d.arc((14, 14, 46, 50), 120, 260, fill=(230, 216, 181, 255), width=4)
  d.arc((22, 14, 54, 50), 120, 260, fill=(230, 216, 181, 255), width=4)
  d.line([(12, 22), (32, 20)], fill=(230, 184, 72, 255), width=2)
  d.line([(10, 34), (30, 32)], fill=(230, 184, 72, 255), width=2)
 elif race == 'craghide':
  d.ellipse((14, 14, 50, 50), outline=(216, 122, 46, 255), width=3)
  d.ellipse((20, 20, 44, 44), fill=(94, 107, 88, 255), outline=(184, 138, 68, 255), width=4)
  d.ellipse((29, 29, 35, 35), fill=(216, 122, 46, 255))
 elif race == 'sparkfinger':
  d.ellipse((18, 22, 46, 50), fill=(48, 52, 58, 255), outline=(217, 155, 38, 255), width=3)
  d.line([(36, 22), (46, 12)], fill=(217, 155, 38, 255), width=3)
  d.ellipse((43, 9, 51, 17), fill=(245, 118, 40, 255))
 elif race == 'gloomskulk':
  d.ellipse((16, 26, 52, 52), fill=(68, 82, 56, 255))
  d.polygon([(18, 44), (42, 14), (46, 18), (24, 48)], fill=(195, 205, 212, 255))
  d.line([(14, 48), (22, 40)], fill=(242, 182, 50, 255), width=3)
 elif race == 'mirecap':
  d.polygon([(26, 14), (38, 14), (36, 24), (48, 46), (16, 46), (28, 24)], fill=(70, 118, 62, 255), outline=(184, 226, 107, 255))
  d.ellipse((20, 34, 44, 46), fill=(157, 104, 212, 255))
  d.ellipse((42, 16, 48, 22), fill=(184, 226, 107, 255))
 elif race == 'goldtooth':
  d.ellipse((18, 18, 46, 46), fill=(245, 200, 66, 255), outline=(168, 120, 24, 255), width=3)
  d.line([(32, 8), (32, 56)], fill=(255, 244, 170, 255), width=2)
  d.line([(8, 32), (56, 32)], fill=(255, 244, 170, 255), width=2)
 elif race == 'hobgoblin':
  d.line([(32, 12), (32, 52)], fill=(140, 153, 166, 255), width=3)
  d.polygon([(32, 14), (50, 24), (32, 38)], fill=(184, 93, 52, 255), outline=(232, 184, 56, 255))
  d.line([(14, 24), (22, 30), (14, 36)], fill=(232, 184, 56, 255), width=3)
  d.line([(14, 34), (22, 40), (14, 46)], fill=(232, 184, 56, 255), width=3)
 return im

if not args.heritages_only:
 for r in RACES:
  race = r['id']
  tex_path = ROOT / f'textures/item/{race}.png'
  tex_path.parent.mkdir(parents=True, exist_ok=True)
  portrait(r).resize((64, 64), Image.Resampling.NEAREST).save(tex_path)
  model = ROOT / f'models/item/{race}_icon.json'
  model.parent.mkdir(parents=True, exist_ok=True)
  model.write_text(json.dumps({'parent': 'minecraft:item/generated',
                               'textures': {'layer0': f'runic_races:item/{race}'}}, indent=2) + '\n',
                   encoding='utf-8')

for r in HERITAGE_RACES:
 race = r['id']
 active = r['powers'][0]
 port = portrait(r).resize((64, 64), Image.Resampling.NEAREST)
 abil = heritage_ability_icon(race, active, r['family'])
 pix = quantize_pixel_icon(abil)
 for path, im in [(ROOT / f'textures/item/{race}.png', port),
                  (ROOT / f'textures/gui/ability/{race}/{active}.png', abil),
                  (PIXEL_ABILITY_ROOT / f'{race}/{active}.png', pix)]:
  path.parent.mkdir(parents=True, exist_ok=True)
  im.save(path)
 model = ROOT / f'models/item/{race}_icon.json'
 model.parent.mkdir(parents=True, exist_ok=True)
 model.write_text(json.dumps({'parent': 'minecraft:item/generated',
                              'textures': {'layer0': f'runic_races:item/{race}'}}, indent=2) + '\n',
                  encoding='utf-8')

if args.preview and not args.heritages_only:
 sheet = Image.new('RGB', (6 * 160, 3 * 130), '#101923')
 d = ImageDraw.Draw(sheet)
 for i, r in enumerate(RACES):
  x = (i % 6) * 160
  y = (i // 6) * 130
  im = portrait(r).resize((80, 80), Image.Resampling.NEAREST)
  sheet.paste(im, (x + 6, y + 8), im)
  icon = ability_icon(f"{r['id']}/{r['powers'][0]}").resize((48, 48), Image.Resampling.LANCZOS)
  sheet.paste(icon, (x + 100, y + 24), icon)
  d.text((x + 7, y + 97), r['display'], fill='#E2E8EC')
 preview = args.output_root / 'build/art/expansion-contact-sheet.png'
 preview.parent.mkdir(parents=True, exist_ok=True)
 sheet.save(preview)

if not args.heritages_only:
 print('Generated 27 expansion/heritage portraits & item models and 10 heritage ability icon pairs (64px + 16px).')
else:
 print('Generated 10 heritage portraits, 10 ability icons (64px + 16px pixel pack), and 10 item models.')
