from pathlib import Path

source = Path('app/build/posters/base/smali/ru/vida/launcher')
activity = source / 'MainActivity.smali'
scene = source / 'SceneView.smali'
hold = 'Lru/vida/launcher/DiskHold;'
browse = '->browse:Ljava/lang/Runnable;'
morning = 'Lru/vida/launcher/SceneView$Morning;->allFiles:Ljava/lang/Runnable;'

def insert(path, method, anchor, code):
    text = path.read_text()
    start = text.index(method)
    end = text.index('.end method', start)
    assert text.count(anchor, start, end) == 1, (method, anchor)
    pos = text.index(anchor, start)
    path.write_text(text[:pos] + code + '\n' + text[pos:])

text = activity.read_text().replace('# static fields', '.implements Lru/vida/launcher/DiskHold$Library;\n\n# static fields', 1)
activity.write_text(text + '''
.method public browseVolume(Ljava/lang/String;)V
    .locals 0
    invoke-direct {p0, p1}, Lru/vida/launcher/MainActivity;->openUsbLibrary(Ljava/lang/String;)V
    return-void
.end method
''')

def bind(view, action):
    return f'    invoke-static {{{view}, {action}}}, {hold}->bind(Landroid/view/View;Ljava/lang/Runnable;)V'

for kind in ('Card', 'Tile'):
    model = source / f'SceneView${kind}.smali'
    field = '.field final action:Ljava/lang/Runnable;'
    model.write_text(model.read_text().replace(field, field + '\n.field browse:Ljava/lang/Runnable;'))
    insert(scene, f'.method private {kind.lower()}(', '    return-object v0',
           f'    iget-object v1, p1, Lru/vida/launcher/SceneView${kind};{browse}\n' + bind('v0', 'v1'))

insert(activity, '.method private dayCards(', '    invoke-static {v2}, Lru/vida/launcher/UsageOrder;->disk',
       f'    iput-object v7, v2, Lru/vida/launcher/SceneView$Card;{browse}')

for method, kind, video, item, temp, anchor in [
    ('toshibaResumeCard', 'Card', 'v4', 'v5', 'v1', '    invoke-static {v5}, Lru/vida/launcher/UsageOrder;->disk'),
    ('diskTile', 'Tile', 'p3', 'v0', 'v1', '    return-object v0')]:
    insert(activity, '.method private '+method+'(', anchor, f'''
    invoke-static {{p0, {video}}}, {hold}->forVideo(Landroid/content/Context;Lru/vida/launcher/UsbVideos$Video;)Ljava/lang/Runnable;
    move-result-object {temp}
    iput-object {temp}, {item}, Lru/vida/launcher/SceneView${kind};{browse}''')

insert(scene, '.method private allFilesTile(', '    return-object v0', bind('v0','p1'))
for button in ('v15', 'v11'):
    anchor = f'    invoke-virtual {{v12, {button}, v1}}, Landroid/widget/LinearLayout;->addView'
    insert(scene, '.method morning(', anchor, f'    iget-object v2, v7, {morning}\n' + bind(button, 'v2'))
