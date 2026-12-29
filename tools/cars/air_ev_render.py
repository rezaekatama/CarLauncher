"""Renders the Air ev of air_ev_body.py with Blender (pip install bpy).

python3 air_ev_render.py <workdir> <environment.hdr> <out.png> view=launcher|orbit:<degrees>[:<height>]|photo:<file.npz>:<name>:<w>:<h> [size=2048] [samples=64] [look=real|clay] [paint=r,g,b] [only=...]
"""
import math
import sys
import bpy
import cv2
import numpy as np
from mathutils import Matrix, Vector
import air_ev_body as car

work, hdr, out = sys.argv[1:4]
opt = dict(a.split('=', 1) for a in sys.argv[4:])
clay = opt.get('look') == 'clay'
data = opt.get('look') if opt.get('look') in ('paint', 'gloss') else None   # pictures that tell the launcher what is where
ORANGE = (.7083, .0953, .0072)   # the launcher paints orange over in the colour that is chosen
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
V = lambda x, y, z: Vector((x, y, z))


# ---------------------------------------------------------------- materials
def math_(t, op, a, b=None, clamp=False):
    n = t.nodes.new('ShaderNodeMath')
    n.operation, n.use_clamp = op, clamp
    for i, v in enumerate((a, b)):
        if v is None:
            continue
        if isinstance(v, (int, float)):
            n.inputs[i].default_value = v
        else:
            t.links.new(v, n.inputs[i])
    return n.outputs[0]


def told(t, shine, painted=0.):
    """Instead of light: how much of it is paint, or how far along the car it is, how much it looks up and how shiny it is."""
    L = t.links.new
    e, o = t.nodes.new('ShaderNodeEmission'), t.nodes.new('ShaderNodeOutputMaterial')
    c = t.nodes.new('ShaderNodeCombineXYZ')
    if data == 'paint':
        for i in range(3):
            L(painted, c.inputs[i]) if not isinstance(painted, float) else None
    else:
        g = t.nodes.new('ShaderNodeNewGeometry')
        at, up = t.nodes.new('ShaderNodeSeparateXYZ'), t.nodes.new('ShaderNodeSeparateXYZ')
        L(g.outputs['Position'], at.inputs[0])
        # y is negative on the near side; the nose lies before all of the side
        far = math_(t, 'MULTIPLY', math_(t, 'ADD', at.outputs[1], .70), -.09)
        L(math_(t, 'ADD', math_(t, 'ADD', math_(t, 'MULTIPLY', at.outputs[0], .925 / 4), .215), far, True), c.inputs[0])
        v = t.nodes.new('ShaderNodeVectorMath'); v.operation = 'REFLECT'
        back = t.nodes.new('ShaderNodeVectorMath'); back.operation = 'SCALE'; back.inputs['Scale'].default_value = -1
        L(g.outputs['Incoming'], back.inputs[0]); L(back.outputs[0], v.inputs[0]); L(g.outputs['Normal'], v.inputs[1]); L(v.outputs[0], up.inputs[0])
        z = up.outputs[2]
        L(math_(t, 'ADD', math_(t, 'MULTIPLY', math_(t, 'MAXIMUM', z, 0.), .72), math_(t, 'MULTIPLY', math_(t, 'ADD', math_(t, 'MINIMUM', z, 0.), .7), .6), True), c.inputs[1])
        if isinstance(shine, float):
            c.inputs[2].default_value = shine
        else:
            L(shine, c.inputs[2])
    L(c.outputs[0], e.inputs[0]); L(e.outputs[0], o.inputs[0])
    o.is_active_output = True


def material(name, base=(0, 0, 0), rough=.5, metal=0., coat=0., glow=None, power=1., sheen=0., clear=0., ior=1.5):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    if clay:
        base, rough, metal, coat, glow, clear = (.35, .36, .38), .6, 0, 0, None, 0
    p = m.node_tree.nodes['Principled BSDF']
    for k, v in (('Base Color', (*base, 1)), ('Roughness', rough), ('Metallic', metal), ('Coat Weight', coat), ('Coat Roughness', .03), ('Sheen Weight', sheen), ('Transmission Weight', clear), ('IOR', ior)):
        p.inputs[k].default_value = v
    if glow:
        p.inputs['Emission Color'].default_value = (*glow, 1)
        p.inputs['Emission Strength'].default_value = power
    if data:
        told(m.node_tree, .79 if name == 'lacquer' else 0.)
    return m


LACQUER = material('lacquer', (.005, .005, .006), .10, coat=1.)
LACQUER.node_tree.nodes['Principled BSDF'].inputs['Specular IOR Level'].default_value = 0
RUBBER = material('rubber', (.010, .010, .010), .55)
TYRE = material('tyre', (.014, .014, .015), .72)
PLASTIC = material('plastic', (.018, .018, .019), .38)
MATT = material('matt', (.012, .012, .013), .75)
CHROME = material('chrome', (.80, .81, .82), .08, 1.)
SILVER = material('silver', (.50, .51, .53), .28, 1.)
COVER = material('cover', (.66, .67, .69), .30, .6, coat=.6)
CLOTH = material('cloth', (.070, .072, .078), .88, sheen=.3)
INLAY = material('inlay', (.21, .215, .22), .8, sheen=.3)
DASH = material('dash', (.028, .029, .032), .55)
LIGHT = material('trim', (.36, .36, .35), .7)
DARK = material('dark', (.012, .012, .013), .8)
DISPLAY = material('display', (.004, .005, .007), .06, coat=1.)
FRAME = material('frame', (.75, .77, .80), .20, .3, coat=.6, glow=(.75, .80, .86), power=.32)
LENS = material('lens', (.92, .95, 1), .0, clear=1., ior=1.45)
BOWL = material('bowl', (.42, .43, .46), .22, 1.)
GLOW = material('glow', (.8, .85, .9), .2, glow=(.86, .94, 1), power=.55)
RED = material('red', (.35, .01, .01), .12, coat=1., glow=(.6, .02, .01), power=.12)


def tree(name):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    m.node_tree.nodes.clear()
    return m, m.node_tree


def principled(t, base, rough, metal=0., coat=0., glow=None, power=0., bump=None):
    p = t.nodes.new('ShaderNodeBsdfPrincipled')
    for k, v in (('Base Color', (*base, 1)), ('Roughness', rough), ('Metallic', metal), ('Coat Weight', coat), ('Coat Roughness', .025)):
        p.inputs[k].default_value = v
    if glow:
        p.inputs['Emission Color'].default_value = (*glow, 1)
        p.inputs['Emission Strength'].default_value = power
    if bump:
        t.links.new(bump, p.inputs['Normal'])
        t.links.new(bump, p.inputs['Coat Normal'])
    return p.outputs[0]


def mix(t, k, a, b):
    m = t.nodes.new('ShaderNodeMixShader')
    t.links.new(k, m.inputs[0]); t.links.new(a, m.inputs[1]); t.links.new(b, m.inputs[2])
    return m.outputs[0]


def pane(t, tint, ior=1.55, sky=0.):
    """Thin glass: what is behind it, darkened, and what it mirrors. sky: how much of an open sky with clouds shows in it."""
    a, g, f = t.nodes.new('ShaderNodeBsdfTransparent'), t.nodes.new('ShaderNodeBsdfGlossy'), t.nodes.new('ShaderNodeFresnel')
    a.inputs[0].default_value = (*tint, 1)
    g.inputs['Roughness'].default_value = .015
    f.inputs['IOR'].default_value = ior
    r = mix(t, f.outputs[0], a.outputs[0], g.outputs[0])
    if not sky:
        return r
    L = t.links.new
    geo, back, v = t.nodes.new('ShaderNodeNewGeometry'), t.nodes.new('ShaderNodeVectorMath'), t.nodes.new('ShaderNodeVectorMath')
    back.operation, back.inputs['Scale'].default_value, v.operation = 'SCALE', -1, 'REFLECT'
    L(geo.outputs['Incoming'], back.inputs[0]); L(back.outputs[0], v.inputs[0]); L(geo.outputs['Normal'], v.inputs[1])
    parts, clouds, ramp = t.nodes.new('ShaderNodeSeparateXYZ'), t.nodes.new('ShaderNodeTexNoise'), t.nodes.new('ShaderNodeValToRGB')
    L(v.outputs[0], parts.inputs[0])
    long = t.nodes.new('ShaderNodeMapping')   # drawn out along the street
    long.inputs['Scale'].default_value, long.inputs['Rotation'].default_value = (1.1, 3.4, 1.6), (0, 0, .5)
    L(v.outputs[0], long.inputs[0]); L(long.outputs[0], clouds.inputs['Vector'])
    clouds.inputs['Scale'].default_value, clouds.inputs['Detail'].default_value, clouds.inputs['Roughness'].default_value = 1.9, 5, .52
    e = ramp.color_ramp.elements
    e[0].position, e[0].color, e[1].position, e[1].color = .40, (.13, .27, .52, 1), .68, (.80, .86, .92, 1)
    L(clouds.outputs[0], ramp.inputs[0])
    light, both_ = t.nodes.new('ShaderNodeEmission'), t.nodes.new('ShaderNodeAddShader')
    L(ramp.outputs[0], light.inputs[0])
    L(math_(t, 'MULTIPLY', math_(t, 'MULTIPLY', math_(t, 'MAXIMUM', parts.outputs[2], 0.), f.outputs[0]), sky), light.inputs[1])
    L(r, both_.inputs[0]); L(light.outputs[0], both_.inputs[1])
    return both_.outputs[0]


# ---------------------------------------------------------------- the body
def body():
    d = np.load(f'{work}/body.npz')
    p, q = d['p'] * (1, -1, 1), d['q']
    me = bpy.data.meshes.new('body')
    me.from_pydata(p.tolist(), [], q.tolist())
    for n in ('front', 'screen', 'rear', 'top', 'arch', 'roof'):
        me.attributes.new(n, 'FLOAT', 'POINT').data.foreach_set('value', d[n].astype(np.float32))
    me.polygons.foreach_set('use_smooth', [True] * len(me.polygons))
    me.normals_split_custom_set_from_vertices((d['n'] * (1, -1, 1)).tolist())
    o = bpy.data.objects.new('body', me)
    scene.collection.objects.link(o)

    m, t = tree('body')
    me.materials.append(m)
    L = t.links.new
    at = lambda n: (lambda a: (setattr(a, 'attribute_name', n), a.outputs['Fac'])[1])(t.nodes.new('ShaderNodeAttribute'))
    geo = t.nodes.new('ShaderNodeNewGeometry')
    xyz = t.nodes.new('ShaderNodeSeparateXYZ')
    L(geo.outputs['Position'], xyz.inputs[0])
    X, Y, Z = xyz.outputs
    v_ = math_(t, 'DIVIDE', Z, car.TALL)

    def seen(names, prefix, along, start, wide):
        uv = t.nodes.new('ShaderNodeCombineXYZ')
        L(math_(t, 'DIVIDE', math_(t, 'SUBTRACT', along, start), wide), uv.inputs[0]); L(v_, uv.inputs[1])
        r = {}
        for n in names:
            i = t.nodes.new('ShaderNodeTexImage')
            i.image = bpy.data.images.load(f'{work}/{prefix}_{n}.png')
            i.image.colorspace_settings.name = 'Non-Color'
            i.extension = 'CLIP'
            L(uv.outputs[0], i.inputs[0])
            r[n] = i.outputs['Color']
        return r
    ramp = lambda v, a, b: (lambda n: ([setattr(n.inputs[i], 'default_value', k) for i, k in ((1, a), (2, b), (3, 0), (4, 1))], L(v, n.inputs[0]), setattr(n, 'clamp', True), n.outputs[0])[3])(t.nodes.new('ShaderNodeMapRange'))
    d_front, d_rear, d_screen, d_top, wheel, d_roof = (at(n) for n in ('front', 'rear', 'screen', 'top', 'arch', 'roof'))
    front, rear, screen, top = ramp(d_front, -.004, .004), ramp(d_rear, -.004, .004), ramp(d_screen, -.001, .001), ramp(d_top, -.003, .003)
    face = ramp(d_front, .001, .0025)   # up to the edge of the fender
    roof_ = ramp(d_roof, -.004, .004)
    on_side = math_(t, 'SUBTRACT', 1, math_(t, 'MAXIMUM', rear, front))
    s = {k: math_(t, 'MULTIPLY', v, on_side) for k, v in seen(('black', 'glass', 'rubber', 'gap'), 'side', X, *car.SIDE).items()}
    s['glass'] = math_(t, 'MULTIPLY', s['glass'], math_(t, 'SUBTRACT', 1, top))
    f = {k: math_(t, 'MULTIPLY', v, face) for k, v in seen(('lamp', 'black', 'drl', 'grille', 'gap'), 'front', Y, *car.FRONT).items()}
    f['gap'] = math_(t, 'MULTIPLY', f['gap'], math_(t, 'LESS_THAN', Z, .9))
    both = lambda *v: v[0] if len(v) == 1 else math_(t, 'MULTIPLY', v[0], both(*v[1:]))
    either = lambda *v: v[0] if len(v) == 1 else math_(t, 'MAXIMUM', v[0], either(*v[1:]))

    # the windscreen, seen from the front: how high its lower edge is, where its printed rim ends
    ay = math_(t, 'ABSOLUTE', Y)
    bent = lambda k: math_(t, 'ADD', Z, math_(t, 'MULTIPLY', math_(t, 'MULTIPLY', ay, ay), k))
    rim = lambda a, k: math_(t, 'SUBTRACT', math_(t, 'ADD', a, math_(t, 'MULTIPLY', Z, k)), ay)   # the pillar, narrowing upwards
    clear = both(screen, top, ramp(rim(.818, -.20), .000, .003), ramp(bent(.08), 1.087, 1.090), ramp(bent(.05), 1.535, 1.532))
    seam = both(screen, top, ramp(math_(t, 'ABSOLUTE', rim(.854, -.19)), .0032, .0022), ramp(bent(.05), 1.560, 1.556))
    lip_ = both(top, ramp(math_(t, 'ABSOLUTE', math_(t, 'SUBTRACT', bent(.05), 1.558)), .0032, .0022), ramp(X, 1.0, .98))
    lid = both(top, math_(t, 'SUBTRACT', 1, screen), ramp(X, .06, .05))
    black_top = both(ramp(d_top, .008, .012), math_(t, 'SUBTRACT', 1, both(math_(t, 'SUBTRACT', 1, screen), math_(t, 'LESS_THAN', X, .06), math_(t, 'LESS_THAN', Z, 1.12))))

    # the light bar
    bx = t.nodes.new('ShaderNodeFloatCurve')
    lerp = lambda pts: car.np.interp
    def along(values):
        c = t.nodes.new('ShaderNodeFloatCurve')
        k = c.mapping.curves[0]
        xs = np.linspace(-.6, .5, 23)
        for i, x in enumerate(xs):
            y = float(values(x))
            if i in (0, len(xs) - 1):
                k.points[0 if i == 0 else -1].location = (0 if i == 0 else 1, y)
            else:
                k.points.new((x + .6) / 1.1, y)
        c.mapping.update()
        L(math_(t, 'DIVIDE', math_(t, 'ADD', X, .6), 1.1), c.inputs['Value'])
        return c.outputs[0]
    zt, zl = along(car.bar_top), along(car.bar_low)
    k = math_(t, 'DIVIDE', math_(t, 'SUBTRACT', zt, Z), math_(t, 'SUBTRACT', zt, zl))
    not_top = math_(t, 'SUBTRACT', 1, math_(t, 'MULTIPLY', top, math_(t, 'LESS_THAN', k, 0)))
    in_bar = both(ramp(k, -.03, .0), ramp(k, 1.03, 1.), ramp(X, .400, .396), not_top)
    strip = lambda a, b: both(ramp(k, a - .012, a + .012), ramp(k, b + .012, b - .012), in_bar)
    end = math_(t, 'ADD', ay, math_(t, 'MULTIPLY', k, .06))
    middle = lambda e: ramp(end, e + .002, e - .002)
    led = both(strip(.31, .53), middle(.640))
    blue = both(strip(.12, .225), middle(.690))
    chrome = either(both(strip(.80, .885), middle(.655)), both(strip(.27, .44), ramp(end, .700, .704)), both(strip(.27, .885), ramp(math_(t, 'ABSOLUTE', math_(t, 'SUBTRACT', end, .652)), .009, .007)))
    lamp_ = both(strip(.44, .84), ramp(end, .661, .664), ramp(end, .728, .724))
    ground = either(both(strip(.56, .80), middle(.640)), .0)

    gaps = either(s['gap'], f['gap'], seam, lip_)
    gaps = math_(t, 'MULTIPLY', gaps, math_(t, 'SUBTRACT', 1, s['glass']))
    sink = math_(t, 'SUBTRACT', 1, gaps)
    steps = sink
    bump = t.nodes.new('ShaderNodeBump')
    bump.inputs['Strength'].default_value, bump.inputs['Distance'].default_value = .8, .003
    L(steps, bump.inputs['Height'])
    B = bump.outputs[0]

    if clay:
        base = principled(t, (.55, .56, .58), .55, bump=B)
        r = mix(t, either(s['black'], black_top, f['black'], in_bar), base, principled(t, (.16, .165, .18), .5, bump=B))
        r = mix(t, either(s['glass'], clear, f['lamp']), r, principled(t, (.05, .07, .10), .3))
        r = mix(t, gaps, r, principled(t, (.01, .01, .01), .8))
        o_ = t.nodes.new('ShaderNodeOutputMaterial'); L(r, o_.inputs[0])
        return o
    colour = ORANGE if opt.get('paint') == 'orange' else tuple(float(c) for c in opt.get('paint', '.80,.81,.82').split(','))
    now = dict(base=(*colour, 1), rough=.30, metal=0., coat=1., glow=(0, 0, 0, 1), spec=.2, shine=.79, painted=1.)

    def layer(k, base, rough, metal=0., coat=0., glow=(0, 0, 0), shine=0.):
        for n, v in (('base', (*base, 1)), ('rough', rough), ('metal', metal), ('coat', coat), ('glow', (*glow, 1)), ('spec', 0. if coat == 1 and not metal else .4), ('shine', shine), ('painted', 0.)):
            old = now[n]
            if old == v:
                continue
            m = t.nodes.new('ShaderNodeMix')
            m.data_type = 'RGBA' if isinstance(v, tuple) else 'FLOAT'
            i, j, o_ = (6, 7, 2) if isinstance(v, tuple) else (2, 3, 0)
            L(k, m.inputs[0])
            for q, w_ in ((i, old), (j, v)):
                if isinstance(w_, (tuple, float, int)):
                    m.inputs[q].default_value = w_
                else:
                    L(w_, m.inputs[q])
            now[n] = m.outputs[o_]
    LACK = ((.005, .005, .006), .09, 0., 1., (0, 0, 0), .79)
    layer(either(s['black'], black_top), *LACK)
    layer(both(rear, ramp(Z, .985, .99)), *LACK)   # the tailgate is black glass
    layer(f['black'], (.028, .029, .031), .42)
    layer(f['grille'], (.006, .006, .006), .7)
    layer(in_bar, *LACK[:5], .24)
    layer(chrome, (.80, .81, .83), .10, 1.)
    layer(lamp_, (.42, .43, .45), .14, .9, 1.)
    layer(blue, (.01, .10, .45), .15, 0., 1., (.010, .11, .48))
    layer(led, (.75, .77, .80), .2, 0., 1., (.39, .42, .45))
    layer(s['rubber'], (.009, .009, .009), .5)
    layer(gaps, (.002, .002, .002), .7)
    layer(ramp(wheel, .0045, .002), (.007, .007, .007), .85)
    back_glass = both(rear, ramp(Z, 1.13, 1.135), ramp(Z, 1.50, 1.495), ramp(ay, .47, .465))
    tinted = either(s['glass'], back_glass)
    if data:
        layer(either(f['lamp'], both(f['drl'], face)), (0, 0, 0), .5, shine=.40)
        layer(clear, (0, 0, 0), .5, shine=.99)
        layer(tinted, (0, 0, 0), .5, shine=.84)
        told(t, now['shine'], now['painted'])
        return o
    p = t.nodes.new('ShaderNodeBsdfPrincipled')
    p.inputs['Coat Roughness'].default_value, p.inputs['Emission Strength'].default_value, p.inputs['Coat IOR'].default_value = .025, 1, 1.45
    for n, i in (('base', 'Base Color'), ('rough', 'Roughness'), ('metal', 'Metallic'), ('coat', 'Coat Weight'), ('glow', 'Emission Color'), ('spec', 'Specular IOR Level')):
        L(now[n], p.inputs[i])
    L(B, p.inputs['Normal']); L(B, p.inputs['Coat Normal'])
    r = p.outputs[0]
    r = mix(t, clear, r, pane(t, (.66, .71, .71), sky=4.6))
    r = mix(t, either(f['lamp'], both(f['drl'], face)), r, pane(t, (.90, .92, .93), 1.30))
    r = mix(t, tinted, r, pane(t, (.30, .32, .32), sky=2.4))
    # the inner faces: trim, but the glass stays glass
    inner = mix(t, either(s['glass'], clear), principled(t, (.10, .10, .10), .8), pane(t, (.55, .58, .58), 1.2))
    r = mix(t, geo.outputs['Backfacing'], r, inner)
    o_ = t.nodes.new('ShaderNodeOutputMaterial'); L(r, o_.inputs[0])
    return o


# ---------------------------------------------------------------- shapes
def add(name, me, mat):
    o = bpy.data.objects.new(name, me)
    scene.collection.objects.link(o)
    me.materials.append(mat)
    return o


def box(name, at, size, mat, tilt=0., soft=.03, turn=0., seg=6, roll=0.):
    """A block with round edges; at x, y (across, near side positive), z; tilt: its top leans back; turn: about the upright."""
    bpy.ops.mesh.primitive_cube_add(size=1)
    o = bpy.context.object
    o.name = name
    o.scale = size
    bpy.ops.object.transform_apply(location=False, rotation=False)
    b = o.modifiers.new('b', 'BEVEL'); b.width = min(soft, min(size) * .499); b.segments = seg; b.limit_method = 'NONE'
    o.data.polygons.foreach_set('use_smooth', [True] * len(o.data.polygons))
    o.matrix_world = Matrix.Translation(V(at[0], -at[1], at[2])) @ Matrix.Rotation(turn, 4, 'Z') @ Matrix.Rotation(tilt, 4, 'Y') @ Matrix.Rotation(roll, 4, 'X')
    o.data.materials.append(mat)
    return o


def rod(name, points, thick, mat, radii=None, closed=False):
    c = bpy.data.curves.new(name, 'CURVE')
    c.dimensions, c.bevel_depth, c.bevel_resolution, c.resolution_u, c.use_fill_caps = '3D', thick, 6, 16, True
    s = c.splines.new('NURBS')
    s.points.add(len(points) - 1)
    for i, p in enumerate(points):
        s.points[i].co = (p[0], -p[1], p[2], 1)
        s.points[i].radius = radii[i] if radii else 1
    s.use_endpoint_u, s.use_cyclic_u, s.order_u = not closed, closed, 4 if len(points) > 3 else min(3, len(points))
    return add(name, c, mat)


def lathe(name, profile, mat, at, n=96):
    """Turned about the axis across the car. profile: (across, radius); across grows outwards on the near side."""
    p = np.array(profile, float)
    a = np.linspace(0, 2 * math.pi, n, endpoint=False)
    v = np.stack([np.outer(np.cos(a), p[:, 1]), np.tile(-p[:, 0], (n, 1)), np.outer(np.sin(a), p[:, 1])], -1).reshape(-1, 3)
    m = len(p)
    f = [(i * m + j, i * m + j + 1, (i + 1) % n * m + j + 1, (i + 1) % n * m + j) for i in range(n) for j in range(m - 1)]
    me = bpy.data.meshes.new(name)
    me.from_pydata(v.tolist(), [], f)
    me.polygons.foreach_set('use_smooth', [True] * len(me.polygons))
    o = add(name, me, mat)
    o.location = V(at[0], -at[1], at[2])
    return o


def plate(name, outline, thick, mat, place, soft=.0015):
    """A flat piece with this outline (a, b); place turns (a, b, height) into the car's x, y, z."""
    c = bpy.data.curves.new(name, 'CURVE')
    c.dimensions, c.extrude, c.bevel_depth, c.bevel_resolution, c.fill_mode = '2D', thick / 2, soft, 3, 'BOTH'
    s = c.splines.new('POLY')
    s.points.add(len(outline) - 1)
    for i, (a, b) in enumerate(outline):
        s.points[i].co = (a, b, 0, 1)
    s.use_cyclic_u = True
    o = add(name, c, mat)
    bpy.context.view_layer.update()
    me = bpy.data.meshes.new_from_object(o.evaluated_get(bpy.context.evaluated_depsgraph_get()))
    v = np.empty(len(me.vertices) * 3); me.vertices.foreach_get('co', v); v = v.reshape(-1, 3)
    # finer, so that it can follow a curved surface
    bpy.data.objects.remove(o)
    p = np.array([place(*q) for q in v]) * (1, -1, 1)
    me.vertices.foreach_set('co', p.ravel())
    me.materials.clear()
    return add(name, me, mat)


def wheel(x, side, turn=0.):
    r, y = .254, .717
    w = .072   # half the tyre's width
    prof = [(-w * .80, .165), (-w, .185), (-w * 1.05, .215), (-w * .98, .238), (-w * .82, .250), (-w * .50, .2535), (0, .254), (w * .50, .2535), (w * .82, .250), (w * .98, .238), (w * 1.05, .215), (w * 1.0, .185), (w * .80, .166), (w * .55, .160)]
    parts = [lathe('tyre', prof, TYRE, (0, 0, 0)), lathe('well', [(-.05, .163), (.03, .160), (.035, .150), (.020, .10), (.024, .0)], MATT, (0, 0, 0))]
    for q in (-.62, -.22, .22, .62):   # grooves in the tread
        parts.append(lathe('groove', [(w * q - .003, .2541), (w * q + .003, .2541)], DARK, (0, 0, 0)))
    for q in (.176, .196, .226):
        parts.append(lathe('line', [(w * 1.055, q), (w * 1.062, q + .001), (w * 1.055, q + .002)], TYRE, (0, 0, 0)))
    parts.append(lathe('rim', [(.040, .164), (.052, .1665), (.057, .163), (.056, .155), (.048, .1525), (.040, .152)], COVER, (0, 0, 0)))
    parts.append(lathe('hub', [(.030, .050), (.043, .046), (.048, .038), (.049, .018), (.049, .0)], PLASTIC, (0, 0, 0)))
    bow = lambda a, b, h: .053 - .05 * a + h
    for i in range(4):
        c, s = math.cos(turn + i * math.pi / 2), math.sin(turn + i * math.pi / 2)
        # a petal: broad and square outside, rounded towards the hub, with a slot along the rim
        p = [(.042, 0), (.044, .016), (.051, .031), (.066, .043), (.090, .050), (.120, .0535), (.1455, .0545), (.150, .048), (.1555, .020), (.1565, 0)]
        p = p + [(a, -b) for a, b in p[-2:0:-1]]
        p = car.curve(p + p[:1], 5)[:-1]
        parts.append(plate('petal', [tuple(q) for q in p], .003, COVER, lambda a, b, h, c=c, s=s: (a * c - b * s, bow(a, b, h), a * s + b * c)))
        sl = [(.1395, -.031), (.1435, -.030), (.1475, 0), (.1435, .030), (.1395, .031), (.1435, 0)]
        parts.append(plate('slot', [tuple(q) for q in car.curve(sl + sl[:1], 6)[:-1]], .001, DARK, lambda a, b, h, c=c, s=s: (a * c - b * s, bow(a, b, h) + .0032, a * s + b * c), .0002))
        q = turn + (i + .5) * math.pi / 2
        parts.append(rod('spoke', [(.03 * math.cos(q), .034, .03 * math.sin(q)), (.15 * math.cos(q), .030, .15 * math.sin(q))], .011, PLASTIC))
    e = bpy.data.objects.new('wheel', None)
    scene.collection.objects.link(e)
    for o in parts:
        o.parent = e
    e.location = V(x, -side * (y - .072), .254 - .006)
    e.scale = (1, side, 1)
    return e


def on_nose(y, z, lift=0.):
    """A point on the front."""
    f = lambda y, z: float(car.nose(np.float64(y), np.float64(z)))
    e = .004
    n = Vector((-1, (f(y + e, z) - f(y - e, z)) / (2 * e), (f(y, z + e) - f(y, z - e)) / (2 * e))).normalized()
    return (f(y, z) + n.x * lift, y + n.y * lift, z + n.z * lift)


def on_screen(x, y, lift=0.):
    s = lambda x, y: float(car.screen(x, y))
    e = .004
    n = Vector((-(s(x + e, y) - s(x - e, y)) / (2 * e), -(s(x, y + e) - s(x, y - e)) / (2 * e), 1)).normalized()
    return (x + n.x * lift, y + n.y * lift, s(x, y) + n.z * lift)


def glass_foot(y, up):
    """A point this far up the windscreen from its foot."""
    lo, hi = -.4, .4
    for _ in range(40):
        m = (lo + hi) / 2
        lo, hi = (m, hi) if car.screen(m, y) < car.hood(m, y) else (lo, m)
    return hi + up * .817, y


def details():
    # ---- lamps: a dark bowl behind the clear cover, two framed projectors
    ys, zs = np.linspace(.45, .660, 26), np.linspace(.545, .80, 26)
    v = [(on_nose(a, b, -.040)[0], -s * a, b) for s in (1, -1) for b in zs for a in ys]
    f = [(k * 676 + j * 26 + i, k * 676 + j * 26 + i + 1, k * 676 + j * 26 + i + 27, k * 676 + j * 26 + i + 26) for k in (0, 1) for j in range(25) for i in range(25)]
    me = bpy.data.meshes.new('bowl'); me.from_pydata(v, [], f)
    me.polygons.foreach_set('use_smooth', [True] * len(me.polygons))
    add('bowl', me, MATT)
    for s in (1, -1):
        for ring, mid in (([(.645, .716), (.560, .722), (.538, .710), (.540, .688), (.560, .676), (.645, .672)], (.605, .698)), ([(.648, .636), (.560, .642), (.537, .628), (.539, .602), (.560, .589), (.650, .585)], (.605, .614))):
            for lift, thick, mat in ((-.014, .0040, FRAME), (-.024, .0075, PLASTIC)):
                rod('ring', [on_nose(a, b, lift)[:1] + (s * a, b) for a, b in car.curve(ring, 6)], thick, mat)
            # two cells of light in a bright tray
            for d in (-.022, .022):
                q = [on_nose(mid[0] + d + u, mid[1] + w_, -.018) for u, w_ in ((-.017, 0), (.017, 0))]
                q = [(x_, s * y_, z_) for x_, y_, z_ in q]
                rod('tray', q, .0165, BOWL)
                q = [on_nose(mid[0] + d + u, mid[1], -.004) for u in (-.011, .011)]
                rod('light', [(x_, s * y_, z_) for x_, y_, z_ in q], .0100, GLOW)
            q = [on_nose(mid[0] + u, mid[1] - .0215, -.012) for u in (-.05, .0, .045)]
            rod('sill', [(x_, s * y_, z_) for x_, y_, z_ in q], .0022, CHROME)
            rod('mark', [on_nose(.645, mid[1] + .004, -.020)[:1] + (s * .650, mid[1] + .004), on_nose(.622, mid[1] + .004, -.022)[:1] + (s * .625, mid[1] + .004)], .0045, CHROME)
        for i in range(9):   # the vent between them
            a = .575 + i * .0085
            rod('rib', [on_nose(a, .650, -.032)[:1] + (s * a, .650), on_nose(a, .661, -.032)[:1] + (s * a, .661)], .0018, MATT)
        # the lamps beside the grille
        n = [on_nose(a, b, -.012)[:1] + (s * a, b) for a, b in ((.620, .417), (.560, .420), (.496, .424))]
        rod('drl', n, .0075, SILVER)
        for z in (.409, .417, .425):
            rod('drl', [on_nose(a, z + (.62 - a) * .05, .001)[:1] + (s * a, z + (.62 - a) * .05) for a in (.618, .56, .498)], .0022, CHROME)
        # mirrors: a broad arm out of the light bar, a rounded head
        y = lambda v: s * v
        rod('foot', [(.40, y(.690), .978), (.415, y(.706), .985), (.440, y(.735), 1.012), (.470, y(.775), 1.050), (.500, y(.810), 1.075), (.53, y(.85), 1.085)], .024, LACQUER, [1.1, 1.05, .95, .9, .9, .7])
        rod('chrome', [(.345, y(.707), .995), (.378, y(.712), .994), (.400, y(.722), 1.003), (.430, y(.752), 1.036), (.458, y(.785), 1.070), (.480, y(.815), 1.084), (.497, y(.86), 1.090), (.502, y(.90), 1.092)], .0062, CHROME, [1, 1, 1, 1, 1, 1, .8, .5])
        head = box('head', (.525, y(.880), 1.128), (.118, .205, .128), LACQUER, soft=.056, seg=16, turn=s * .16, tilt=.10)
        sub = head.modifiers.new('t', 'SIMPLE_DEFORM'); sub.deform_method = 'TAPER'; sub.deform_axis = 'Y'; sub.factor = .28 * s
        box('mirror', (.571, y(.880), 1.131), (.012, .150, .085), CHROME, soft=.005, turn=s * .16, tilt=.10)
        rod('blink', [(.468, y(.90), 1.098), (.478, y(.945), 1.100), (.500, y(.975), 1.102)], .004, SILVER)
        # door handle: an upright bar in the black panel
        box('hollow', (1.448, y(car.width(1.448, 1.055) - .004), 1.055), (.050, .012, .125), DARK, soft=.005)
        box('handle', (1.447, y(car.width(1.447, 1.055) + .009), 1.056), (.026, .014, .112), SILVER, soft=.006, roll=-s * .17)
    c = on_nose(0, .525, 0)
    box('mount', (c[0] - .004, 0, .528), (.030, .462, .150), PLASTIC, soft=.007)
    # ---- slats of the opening in the bumper
    for z in (.366, .388, .410):
        rod('slat', [on_nose(a, z, -.024) for a in np.linspace(-.47, .47, 25)], .0055, PLASTIC)
    for i, a in enumerate(np.linspace(-.44, .44, 13)):
        if abs(a) > .08:
            c = on_nose(a, .388, -.020)
            box('bar', (c[0], a, .388 + (.011 if i % 2 else -.011)), (.018, .007, .040), PLASTIC, soft=.002)
    c = on_nose(0, .388, -.010); box('sensor', c, (.03, .13, .066), PLASTIC, soft=.006)
    # ---- the sign: a lid with the maker's W
    w1 = [(-.097, .873), (-.066, .873), (-.061, .869), (-.047, .8445), (-.081, .8445)]
    w2 = [(-.0785, .838), (-.0435, .838), (-.025, .809), (-.056, .809), (-.063, .813)]
    w3 = [(0, .841), (.019, .808), (0, .774), (-.019, .808)]
    mirror_ = lambda q: [(-a, b) for a, b in q]
    for q in (w1, mirror_(w1), w2, mirror_(w2), w3):
        q = [tuple(v) for a, b in zip(q, q[1:] + q[:1]) for v in np.linspace(a, b, 4, endpoint=False)]
        plate('sign', q, .003, LACQUER, lambda a, b, h: on_nose(a, b, h + .001), .0008)
    # the camera under the bar
    c = on_nose(0, .905, .012); box('camera', c, (.024, .030, .024), PLASTIC, soft=.008)
    # ---- wipers, parked along the foot of the windscreen
    for blade, arm in ((((.52, .030), (.36, .052), (.18, .066), (.02, .066), (-.10, .056)), ((.40, -.008), (.30, .022), (.20, .068))),
                       (((.02, .036), (-.14, .060), (-.30, .074), (-.44, .072), (-.55, .060)), ((-.10, -.008), (-.20, .024), (-.29, .076)))):
        P = lambda q, lift: on_screen(*glass_foot(q[0], q[1]), lift)
        rod('rubber', [P(q, .004) for q in blade], .0032, RUBBER)
        rod('spine', [P(q, .013) for q in blade], .0062, PLASTIC, [.6, 1, 1.15, 1, .55])
        rod('arm', [P(arm[0], .012), P(arm[1], .024), P(arm[2], .024)], .0082, PLASTIC, [1.25, 1, .7])
        c = P(arm[0], .006); rod('pivot', [c, (c[0] - .005, c[1], c[2] + .018)], .015, PLASTIC)
        rod('clip', [P((arm[2][0] + .022, arm[2][1]), .019), P(arm[2], .024), P((arm[2][0] - .022, arm[2][1]), .019)], .0088, PLASTIC, [.7, 1.1, .7])
    # ---- back: spoiler, light bar, lamps, bumper
    T = lambda y, z, lift=0.: (float(car.tail(np.float64(y), np.float64(z))) + lift, y, z)
    rod('spoiler', [(T(a, 1.55)[0] - .02, a, 1.565 - .10 * a * a) for a in np.linspace(-.47, .47, 15)], .026, LACQUER, [.12, .55, .9] + [1] * 9 + [.9, .55, .12])
    rod('tail light', [T(a, 1.052, .004) for a in np.linspace(-.55, .55, 21)], .009, RED)
    rod('tail light', [T(a, 1.028, .004) for a in np.linspace(-.55, .55, 21)], .005, CHROME)
    for s in (1, -1):
        q = [(.45, .84), (.60, .86), (.61, .74), (.605, .665), (.49, .665), (.46, .74)]
        plate('tail lamp', [tuple(v) for v in car.curve(q + q[:1], 6)[:-1]], .012, LACQUER, lambda a, b, h: (T(a, b)[0] + h - .012, s * a, b))
        for z in (.70, .745, .79):
            rod('tail lamp', [(T(a, z)[0] - .004, s * a, z) for a in (.49, .54, .585)], .006, RED)


def cabin():
    # right-hand drive; the near side is the passenger's
    for y in (.335, -.335):
        for row, x, k, w in ((0, .90, 1., .43), (1, 1.62, .93, .43)):
            lean = math.radians(15)
            box('back', (x + .06, y, .800), (.14, w, .56 * k), CLOTH, lean, .060)
            box('inset', (x - .010, y, .800), (.07, w * .56, .46 * k), INLAY, lean, .034)
            for d in (-1, 1):
                box('wing', (x + .010, y + d * w * .41, .77), (.15, .070, .46 * k), CLOTH, lean, .033)
            box('rest', (x + .165, y, 1.175 * (.6 + .4 * k)), (.095, .235, .155), CLOTH, lean, .045)
            for d in (-.05, .05):
                rod('post', [(x + .125, y + d, 1.03), (x + .155, y + d, 1.12)], .006, SILVER)
            box('seat', (x - .21, y, .50), (.50, w, .17), CLOTH, soft=.07)
    box('dash', (.235, 0, .88), (.36, 1.27, .24), DASH, -.08, .060)
    box('ledge', (.10, 0, .965), (.34, 1.25, .06), DASH, -.03, .028)
    box('band', (.408, .0, .905), (.03, 1.22, .075), INLAY, 0, .014)
    box('screens', (.375, -.14, 1.035), (.022, .62, .150), DISPLAY, .14, .009)
    box('screens', (.392, -.14, 1.034), (.022, .635, .164), PLASTIC, .14, .010)
    # the steering wheel
    at, tilt = V(.60, .335, .985), Matrix.Rotation(math.radians(-64), 4, 'Y')
    frame = Matrix.Translation(at) @ tilt
    bpy.ops.mesh.primitive_torus_add(major_radius=.178, minor_radius=.0155, major_segments=96, minor_segments=18)
    o = bpy.context.object; o.matrix_world = frame; o.data.materials.append(PLASTIC)
    o.data.polygons.foreach_set('use_smooth', [True] * len(o.data.polygons))
    bpy.ops.mesh.primitive_cylinder_add(radius=.066, depth=.05, vertices=48)
    o = bpy.context.object; o.matrix_world = frame; o.data.materials.append(PLASTIC)
    b = o.modifiers.new('b', 'BEVEL'); b.width, b.segments = .02, 5
    for q in ((0, 1), (0, -1), (1, 0), (-1, 0))[:3]:
        a, e = frame @ V(q[0] * .03, q[1] * .03, 0), frame @ V(q[0] * .172, q[1] * .172, 0)
        rod('spoke', [(a.x, -a.y, a.z), (e.x, -e.y, e.z)], .0145, PLASTIC)
    rod('column', [(.60, -.335, .985), (.36, -.335, .87)], .036, DASH)
    # mirror, roof lining, floor, and the pillars seen from inside
    box('mirror', (.62, 0, 1.455), (.032, .235, .066), PLASTIC, .15, .024)
    rod('stalk', [(.60, 0, 1.46), (.585, 0, 1.535)], .012, PLASTIC)
    box('floor', (1.15, 0, .30), (2.3, 1.22, .04), DARK, soft=.01)
    box('wall', (.02, 0, .62), (.04, 1.24, .62), DARK, soft=.01)
    box('shelf', (2.17, 0, .75), (.05, 1.05, .75), DARK, .05, .01)
    box('lining', (1.42, 0, 1.575), (1.24, .86, .012), LIGHT, soft=.005)
    box('beam', (.80, 0, 1.540), (.12, .84, .022), LIGHT, .35, .010)
    within = lambda x, z, r: float(car.width(np.float64(x), np.float64(z))) - r - .020
    for s in (1, -1):
        box('door', (.95, s * .655, .66), (1.25, .04, .74), DARK, soft=.015)
        box('sill', (.95, s * .620, 1.050), (1.15, .055, .045), DASH, soft=.018)
        rod('a pillar', [(x, s * (within(x, car.screen(x, .6), .02) - .035), car.screen(x, .60) - .060) for x in (.12, .30, .55, .72)], .018, LIGHT)
        rod('b pillar', [(1.46, s * within(1.46, z, .04), z) for z in (1.0, 1.25, 1.50)], .038, LIGHT)
        rod('c pillar', [(2.05, s * within(2.05, z, .08), z) for z in (1.0, 1.25, 1.48)], .075, LIGHT)
        rod('rail', [(.86, s * .455, 1.530), (1.4, s * .455, 1.550), (2.0, s * .44, 1.535)], .020, LIGHT)
    for x, y in ((0, 0), (2.01, 0)):
        rod('axle', [(x, -.60, .25), (x, .60, .25)], .035, DARK)
    box('under', (1.0, 0, .21), (2.4, 1.0, .10), DARK, soft=.02)


only = opt.get('only')
if only == 'wheel':
    wheel(0, 1, math.radians(45))
else:
    body()
    details()
    if not clay:
        cabin()
    for x in (0, 2.01):
        for s in (1, -1):
            if 'nowheels' not in opt:
                wheel(x, s, math.radians(20 if s > 0 else 45))
    # the road only throws light back
    bpy.ops.mesh.primitive_plane_add(size=40)
    o = bpy.context.object
    o.data.materials.append(material('road', (.10, .10, .105), .8))
    o.visible_camera = view_road = opt['view'].startswith('orbit')

# ---------------------------------------------------------------- light and camera
w = bpy.data.worlds.new('w')
scene.world = w
w.use_nodes = True
t = w.node_tree
bg = t.nodes['Background']
e, mp, tc = t.nodes.new('ShaderNodeTexEnvironment'), t.nodes.new('ShaderNodeMapping'), t.nodes.new('ShaderNodeTexCoord')
im = cv2.imread(hdr, cv2.IMREAD_UNCHANGED)
wide = im.shape[1]
im = cv2.GaussianBlur(np.hstack([im[:, -200:], im, im[:, :200]]), (0, 0), wide / 360 * float(opt.get('soft', 1.6)))[:, 200:200 + wide]
cv2.imwrite(f'{work}/light.hdr', im)
e.image = bpy.data.images.load(f'{work}/light.hdr')
grey = t.nodes.new('ShaderNodeHueSaturation')
grey.inputs['Saturation'].default_value = float(opt.get('hue', .35))
mp.inputs['Rotation'].default_value[2] = math.radians(float(opt.get('turn', 200)))
t.links.new(tc.outputs['Generated'], mp.inputs[0]); t.links.new(mp.outputs[0], e.inputs[0]); t.links.new(e.outputs[0], grey.inputs['Color']); t.links.new(grey.outputs[0], bg.inputs[0])
bg.inputs[1].default_value = float(opt.get('power', 1))

r = scene.render
size = int(opt.get('size', 2048))
cam = bpy.data.cameras.new('c')
o = bpy.data.objects.new('c', cam)
scene.collection.objects.link(o)
scene.camera = o
cam.sensor_fit, cam.sensor_width, cam.clip_start = 'HORIZONTAL', 36, .05
kind, *arg = opt['view'].split(':')


def look(right, up, back, eye, f):
    m = Matrix((right, up, back)).transposed().to_4x4()
    m.translation = eye
    o.matrix_world = m
    cam.lens = f * 36


if kind == 'photo':
    from scipy.spatial.transform import Rotation
    z = np.load(arg[0]); C = z['C'][list(z['cams']).index(arg[1])]
    R = Rotation.from_rotvec(C[:3]).as_matrix()
    look(R[0], -R[1], -R[2], -R.T @ C[3:6], math.exp(C[6]))
    r.resolution_x, r.resolution_y = size, round(size * int(arg[3]) / int(arg[2]))
elif kind == 'orbit':
    a = math.radians(float(arg[0])); high = float(arg[1]) if len(arg) > 1 else 1.3; far = 6.2
    mid = V(.97, 0, .78)
    eye = mid + V(-math.sin(a) * far, -math.cos(a) * far, high - .78)
    b = (eye - mid).normalized(); right = V(0, 0, 1).cross(b).normalized()
    look(right, b.cross(right), b, eye, 1.72)
    r.resolution_x, r.resolution_y = size, round(size * .6)
elif kind == 'face':
    look(V(1, 0, 0), V(0, 0, 1), V(0, -1, 0), V(0, -5, .248), 1)
    cam.type, cam.ortho_scale = 'ORTHO', .36
    r.resolution_x = r.resolution_y = size
elif kind == 'launcher':
    # the launcher's own camera, 1.006 m above the road; the car stands with its near front wheel at (.627, 4.14)
    px, py, turn = (float(v) for v in opt.get('stand', '.627,4.14,49.46').split(','))
    c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
    # from the launcher's metres to the car's: its x along (c, s), its y along (-s, c)
    to = lambda x, y, z: V(c * x + s * y, -s * x + c * y, z)
    # it stands as large as the launcher's other cars leave room for, seen just as if it stood a little further off
    k = float(opt.get('scale', .925))
    foot = to(px, py, 0) - V(0, -.717, 0) * k
    look(to(1, 0, 0), V(0, 0, 1), -to(0, 1, 0), (to(0, 0, 1.006) - foot) / k, 1473 / 900)
    cam.shift_x, cam.shift_y = (722 + 450 - 1004) / 900, -(128 + 279.75 - 297) / 900
    r.resolution_x, r.resolution_y = size, round(size * 559.5 / 900)
r.engine = 'CYCLES'
r.film_transparent = True
r.image_settings.file_format, r.image_settings.color_mode, r.image_settings.color_depth = 'PNG', 'RGBA', '16'
c = scene.cycles
c.device, c.samples, c.use_denoising, c.max_bounces, c.transparent_max_bounces = 'CPU', int(opt.get('samples', 64)), True, 7, 24
c.sample_clamp_indirect = 4
scene.view_settings.view_transform = opt.get('tone', 'Standard')
scene.view_settings.exposure = float(opt.get('exposure', 0))
if data:
    scene.view_settings.view_transform, c.use_denoising = 'Raw', False
if 'crop' in opt:   # x0,y0,x1,y1 as parts of the picture, from the top left
    x0, y0, x1, y1 = (float(v) for v in opt['crop'].split(','))
    r.use_border = r.use_crop_to_border = True
    r.border_min_x, r.border_max_x, r.border_min_y, r.border_max_y = x0, x1, 1 - y1, 1 - y0
r.filepath = out
if 'places' in opt:
    import json
    from bpy_extras.object_utils import world_to_camera_view
    bpy.context.view_layer.update()

    def spot(x, y, z):
        v = world_to_camera_view(scene, o, V(x, -y, z))
        return v.x, 1 - v.y

    def ring(x, r_, y):
        return [spot(x + r_ * math.cos(a), y, .248 + r_ * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 72, endpoint=False)]
    face = on_nose(0, .528, .020)[0]
    led = lambda y: next((x_, y, float(car.bar_top(x_) * .605 + car.bar_low(x_) * .395)) for x_ in [on_nose(y, .95, .013)[0]])
    json.dump(dict(plate=[spot(face, a, b) for a, b in ((-.215, .5955), (.215, .5955), (.215, .4605), (-.215, .4605))],
                   lamps=[spot(*on_nose(.605, .656)), spot(on_nose(.605, .656)[0], -.605, .656)],
                   led=[spot(*led(y)) for y in np.linspace(-.60, .60, 27)],
                   rims=[ring(x_, .1645, .7045) for x_ in (0, 2.01)], tyres=[ring(x_, .252, .714) for x_ in (0, 2.01)]), open(opt['places'], 'w'))
if 'blend' in opt:
    bpy.ops.wm.save_as_mainfile(filepath=opt['blend'])
bpy.ops.render.render(write_still=True)
