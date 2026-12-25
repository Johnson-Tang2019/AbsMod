"""Build the Petalweaver TaCZ geometry and gameplay data. Textures come from art/petalweaver."""
from pathlib import Path
import json


ROOT = Path(__file__).resolve().parents[2] / '1.21.1NeoForge/src/main/resources'
ASSETS = ROOT / 'assets/absmod'
DATA = ROOT / 'data/absmod'
AMMO = 'absmod:petal_charge'
ROUTES = (
    # Per-hit prototype before armor, distance and TaCZ server multipliers.
    ('', 480, [1.7, 2.05, 2.5, 3.0, 3.65, 4.4, 5.3, 6.4, 7.7], 1.5),
    ('dark_', 420, [2.85, 3.55, 4.45, 5.45, 6.6, 8.0, 9.6, 11.4], 1.95),
)


def save(path, data, compact=False):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=None if compact else 2,
                               separators=(',', ':') if compact else None) + '\n', encoding='utf-8', newline='\n')


def recipe(path, parts, result):
    save(DATA / ('recipe/arsenal/' + path + '.json'), {
        'neoforge:conditions': [{'type': 'neoforge:mod_loaded', 'modid': 'tacz'}],
        'type': 'tacz:gun_smith_table_crafting',
        'materials': [{'item': {'item': item}, 'count': count} for item, count in parts],
        'result': result,
    })


def projectile(damage, dark):
    return {
        'life': 0.48, 'bullet_amount': 1, 'damage': damage, 'tracer_count_interval': 1,
        'extra_damage': {
            'armor_ignore': 0.10 if dark else 0.05, 'head_shot_multiplier': 1.25,
            'damage_adjust': [
                {'distance': 15 if dark else 18, 'damage': damage},
                {'distance': 32, 'damage': round(damage * .65, 3)},
                {'distance': 'infinite', 'damage': round(damage * .32, 3)}
            ]},
        'speed': 112, 'gravity': .08, 'knockback': 0, 'friction': .014, 'ignite': False, 'pierce': 1
    }


def gun(key, tier, dark, rpm, damage, empty):
    route = 'dusk' if dark else 'dawn'
    skin = 'moonlight' if dark else 'daydream'
    save(DATA / f'index/guns/{key}.json', {
        'name': f'gun.absmod.{key}', 'display': f'absmod:{key}', 'data': f'absmod:{key}',
        'tooltip': 'gun.absmod.petals.' + route, 'type': 'rifle', 'sort': 80 + 10 * dark + tier,
    })
    save(DATA / f'data/guns/{key}.json', {
        'allow_ammo_unload': True, 'ammo': AMMO, 'rpm': rpm, 'bullet': projectile(damage, dark),
        'ammo_amount': 22 + 2 * tier, 'bolt': 'open_bolt',
        'reload': {'type': 'magazine',
                   'feed': {'empty': empty - .4, 'tactical': round(empty * .5, 3)},
                   'cooldown': {'empty': empty, 'tactical': round(empty * .76, 3)}},
        'draw_time': .38, 'put_away_time': .25, 'aim_time': .19, 'sprint_time': .14,
        'weight': 2.8 if not dark else 3.5,
        'movement_speed': {'base': 0, 'aim': -.13, 'reload': -.08},
        'fire_mode': ['auto', 'semi'], 'allow_attachment_types': ['scope'],
        'builtin_attachments': {'scope': {'attachments': ['absmod:snowfall'],
                                          'default_attached': 'absmod:snowfall',
                                          'display_attachment': 'absmod:snowfall'}},
        'recoil': {
            'pitch': [{'time': 0, 'value': [.3, .44] if dark else [.2, .28]},
                      {'time': .08, 'value': [-.14, -.1]}, {'time': .16, 'value': [0, 0]}],
            'yaw': [{'time': 0, 'value': [-.11, .11]}, {'time': .1, 'value': [0, 0]}]},
        'inaccuracy': {'stand': 2.1, 'move': 3.4, 'sneak': 1.35, 'lie': .65, 'aim': .23}
    })
    save(DATA / f'tacz_tags/attachments/allow_attachments/{key}.json', ['absmod:snowfall'])
    save(ASSETS / f'display/guns/{key}.json', {
        'state_machine': 'tacz:default_state_machine_v2', 'ads_preset': 'tacz:renew',
        'model': f'absmod:gun/{key}', 'texture': f'absmod:gun/uv/{skin}',
        'slot': f'absmod:gun/slot/{skin}', 'hud': f'absmod:gun/hud/{skin}',
        'animation': 'absmod:petal_' + route, 'use_default_animation': 'rifle',
        'third_person_animation': 'default',
        'transform': {'scale': {'thirdperson': [.63]*3, 'ground': [.43]*3, 'fixed': [.57]*3}},
        'muzzle_flash': {'type': 'renew', 'texture': 'absmod:flash/petal_' + route, 'scale': .85,
                         'smoke_scale': .08, 'initial_speed_scale': .35},
        'iron_zoom': 1.8, 'model_fov': 62, 'zoom_model_fov': 48,
        'sounds': {name: 'absmod:petal/' + name for name in (
            'shoot', 'shoot_3p', 'reload_empty', 'reload_tactical', 'draw', 'put_away', 'inspect', 'inspect_empty')}
    })


def ammo():
    save(DATA / 'index/ammo/petal_charge.json', {
        'name': 'ammo.absmod.petal_charge', 'display': AMMO, 'stack_size': 64, 'sort': 80
    })
    save(ASSETS / 'display/ammo/petal_charge.json', {
        'model': 'absmod:ammo/petal_charge', 'texture': 'absmod:gun/uv/daydream',
        'slot': 'absmod:ammo/slot/petal_charge', 'tracer_color': '#FFA7D5',
        'hit_surface_particles': [
            {'name': 'minecraft:cherry_leaves', 'count': 2, 'life_time': 10, 'color': '#FFF6FA',
             'scale': .6, 'surface_offset': .04, 'random_offset': .02, 'normal_speed': .06,
             'random_speed': .015, 'spread_angle': 25}],
        'transform': {'scale': {'thirdperson': [.5]*3, 'ground': [.5]*3, 'fixed': [1.1]*3}}
    })
    recipe('blossom_gun', [('minecraft:iron_ingot', 8), ('minecraft:cherry_planks', 4),
                           ('minecraft:amethyst_shard', 2), ('minecraft:pink_petals', 4)],
           {'type': 'gun', 'id': 'absmod:blossom_gun'})
    recipe('petal_charge', [('minecraft:copper_ingot', 2), ('minecraft:pink_petals', 1),
                            ('minecraft:amethyst_shard', 1)],
           {'type': 'ammo', 'id': AMMO, 'count': 64})



# TaCZ owns the rig. PetalShell adds sculpted surfaces at the named rig anchors on the render thread.
class Model:
    def __init__(self):
        self.bones = {}

    def bone(self, name, pos, parent='root', rotation=None):
        row = dict(name=name, pivot=pos)
        if parent:
            row['parent'] = parent
        if rotation:
            row['rotation'] = rotation
        self.bones[name] = row

    def bake(self, key, kind='gun'):
        save(ASSETS / f'geo_models/{kind}/{key}.json',
             {'format_version': '1.12.0', 'minecraft:geometry': [{
                 'description': {'identifier': 'geometry.absmod.' + key, 'texture_width': 2172,
                                 'texture_height': 1978, 'visible_bounds_width': 6, 'visible_bounds_height': 4,
                                 'visible_bounds_offset': [0, .5, 0]},
                 'bones': list(self.bones.values())}]}, compact=True)


def optic():
    save(DATA / 'index/attachments/snowfall.json', {
        'hidden': True, 'builtin_attachment': True, 'name': 'attachment.absmod.snowfall',
        'type': 'scope', 'display': 'absmod:snowfall', 'data': 'absmod:snowfall', 'sort': 80})
    save(DATA / 'data/attachments/snowfall.json', {'weight': .12, 'ads_addend': .025})
    save(ASSETS / 'display/attachments/snowfall.json', {
        'slot': 'absmod:attachment/slot/snowfall', 'model': 'absmod:attachment/snowfall',
        'texture': 'absmod:gun/uv/daydream', 'zoom': [1.8, 3.5], 'views': [1, 1],
        'views_fov': [45, 36], 'scope': True, 'sight': False, 'fov': 45,
    })
    m = Model()
    m.bone('scope_view', (0, 3.45, 19.80), None)
    m.bone('absmod_opal_loft', (0, 0, 0), None)
    m.bake('snowfall', 'attachment')


def shape(key, tier):
    m = Model()
    bone = m.bone
    bone('root', [0, 6, 3], None)
    bone('body', [0, 7.2, 1])
    bone('magazine', [0, 5.3, -5.0])
    bone('bolt', [0, 8.3, 2])
    bone('pulse_illuminated', [0, 7.3, -5])
    bone('charm', [0, 7.94, 11.94])
    bone('absmod_tier_' + str(tier), [0, 0, 0], 'body')
    bone('grasp', [0, 5, -11])
    bone('lefthand', [-6, 19, 0], 'grasp')
    bone('lefthand_pos', [0, 8, 0], 'lefthand')
    bone('righthand', [6, 19, 0])
    bone('righthand_pos', [0, 8, 0], 'righthand')
    bone('absmod_pearl_loft', [0, 0, 0], 'body')
    bone('muzzle_flash', [0, 7.91, -31.6], 'body')
    bone('scope_pos', [0, 8.96, -1.67], 'body')
    bone('camera', [5, 15, 21], None)
    bone('view', [0, 0, 0], None)
    for name, pivot in [('idle_view', [7.25, 15.36, 24.9]), ('iron_view', [0, 10.11, 18.5]),
                        ('refit_view', [39, 6.6, -5]), ('refit_scope_view', [33, 10, -2])]:
        bone(name, pivot, 'view')
    bone('positioning', [0, 0, 0], None)
    bone('thirdperson_hand', [1.1, 5.6, 2.7], 'positioning')
    bone('fixed', [0, 6.8, -7.3], 'positioning', [0, 90, 0])
    bone('ground', [0, -1.5, 0], 'positioning')
    m.bake(key)


def crystal():
    m = Model()
    m.bone('root', [0, 0, 0], None)
    m.bone('body', [0, 4, 0])
    materials = {'pearl': (700, 800, 240, 310), 'gold': (15, 1390, 119, 535),
                 'rose': (175, 1400, 113, 453), 'crystal': (652, 1392, 530, 516)}
    for material, y, diameter, height in [('gold', .48, 3.16, .42), ('pearl', 1.18, 3.3, 1.36),
                                          ('gold', 1.94, 3, .24), ('crystal', 4.15, 2.67, 4.49),
                                          ('pearl', 6.77, 3.25, 1.12), ('rose', 7.51, 3.19, .39),
                                          ('gold', 7.87, 2.44, .34)]:
        u, v, w, h = materials[material]
        uv = {side: dict(uv=[u, v], uv_size=[w, h]) for side in ('north', 'south', 'east', 'west', 'up', 'down')}
        m.bones['body'].setdefault('cubes', []).append(
            dict(origin=[-diameter/2, y-height/2, -diameter/2], size=[diameter, height, diameter], uv=uv))
    m.bake('petal_charge', 'ammo')


def animation(dark, empty):
    clips = {}

    def track(rows, length=1):
        return {str(round(t * length, 4)): list(values) for t, *values in rows}

    def clip(name, length, bones):
        clips[name] = dict(animation_length=length, bones=bones)

    zero = [0, 0, 0]
    idle = {'lefthand': {'rotation': [108, -33, -139], 'position': [6.4, -15.70, -10.26], 'scale': [1, 1.98, 1]},
            'righthand': {'rotation': [121, 13, -167], 'position': [-5.49, -16.49, 3.64], 'scale': [1, 2.12, 1]}}
    clip('static_idle', .25, idle)
    clip('static_bolt_caught', .25, {**idle, 'bolt': {'position': [0, 0, .8]}})
    for name, length, reverse in [('draw', .38, False), ('put_away', .25, True)]:
        s = 0 if not reverse else 1
        clip(name, length, {
            'root': {'position': track([(s, 1.4, -7, 2), (.5, 0, -1.5, 1.1), (1-s, *zero)], length),
                     'rotation': track([(s, -47, 22, -20), (.55, -8, 9, -6), (1-s, *zero)], length)},
            'charm': {'rotation': track([(0, *zero), (.6, 27, 0, -17), (1, *zero)], length)}
        })
    clip('shoot', .12, {
        'root': {'position': track([(0, *zero), (.026, 0, .06, .53 if dark else .36), (.12, *zero)]),
                 'rotation': track([(0, *zero), (.035, 1.55 if dark else .88, -.12, .38), (.12, *zero)])},
        'bolt': {'position': track([(0, *zero), (.035, 0, 0, 1.6), (.107, *zero)])},
        'pulse_illuminated': {'scale': track([(0, 1, 1, 1), (.052, 1.045, 1.055, 1.001), (.12, 1, 1, 1)])},
        'charm': {'rotation': track([(0, *zero), (.065, -14, 0, -11), (.12, *zero)])}
    })
    for name, length in [('reload_empty', empty), ('reload_tactical', round(empty*.76, 3))]:
        def frames(keys):
            return track(keys, length)
        carry = frames([(0, *zero), (.16, *zero), (.37, -.45, -8.15, -3.45), (.49, -1.2, -10.7, -3.88),
                        (.60, -.25, -4.3, -1.72), (.704, 0, .23, 0), (.75, *zero), (1, *zero)])
        clip(name, length, {
            'root': {'position': frames([(0, *zero), (.19, .8, 4.85, -2.68), (.51, 2.7, 6.36, -5.26),
                                         (.705, 2.1, 6.28, -4.8), (.87, 1.3, 1.8, -1.8), (1, *zero)]),
                     'rotation': frames([(0, *zero), (.17, 5, -24, -18), (.51, 7, -37, -29),
                                         (.72, 7, -34, -21), (.87, 4, -19, -10), (1, *zero)])},
            'magazine': {'position': carry, 'rotation': frames([(0, *zero), (.2, *zero),
                         (.41, -16, -22, 7), (.54, 13, 19, 4), (.67, *zero), (1, *zero)])},
            'grasp': {'position': frames([(0, *zero), (.155, .75, -.86, 3.8), (.4, .41, -9.04, .48),
                                             (.49, -.3, -11.66, .18), (.69, .75, -1.02, 3.8), (.8, .84, -1.8, 3.8), (1, *zero)])},
            'bolt': {'position': frames([(0, *zero), (.77, *zero), (.844, 0, 0, 1.5), (.925, *zero)])},
            'charm': {'rotation': frames([(0, *zero), (.22, 25, 0, 29), (.44, 3, 0, 20),
                                          (.68, -15, 12, 32), (.89, 16, 0, -11), (1, *zero)])}
        })
    for name in ('inspect', 'inspect_empty'):
        clip(name, 2.4, {
            'root': {'position': track([(0, *zero), (.5, -1.35, 7.46, -10.36), (1.55, -.88, 7.5, -9.22), (2.4, *zero)]),
                     'rotation': track([(0, *zero), (.55, 3, -66, -10), (1.13, 3, -72, 8),
                                        (1.87, 5, -24, 24), (2.4, *zero)])},
            'grasp': {'position': track([(0, *zero), (.29, .15, -.47, -2.2), (.58, .24, .21, -5.77),
                                          (1.45, .1, .18, -5.76), (2.04, .4, -.31, -1.7), (2.4, *zero)]),
                      'rotation': track([(0, *zero), (.56, -25, -9, 4), (1.53, -27, -11, 5), (2.4, *zero)])},
            'charm': {'rotation': track([(0, *zero), (.65, 19, 3, -28), (1.7, -12, 8, 18), (2.4, *zero)])}
        })
    key = 'dusk' if dark else 'dawn'
    save(ASSETS / f'animations/petal_{key}.animation.json', {'format_version': '1.8.0', 'animations': clips})


def main():
    ammo()
    crystal()
    optic()
    for prefix, rpm, damages, empty in ROUTES:
        dark = bool(prefix)
        animation(dark, empty)
        for tier, damage in enumerate(damages, 1):
            key = prefix + 'blossom_gun' + (f'_stage_{tier}' if tier > 1 else '')
            gun(key, tier, dark, rpm, damage, empty)
            shape(key, tier)


if __name__ == '__main__':
    main()
