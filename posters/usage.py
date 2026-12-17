from pathlib import Path

source = Path('app/build/posters/base/smali/ru/vida/launcher')
activity = source / 'MainActivity.smali'
scene = source / 'SceneView.smali'
usage = 'Lru/vida/launcher/UsageOrder;'
context = 'Landroid/content/Context;'
model = 'Lru/vida/launcher/SceneView$Morning;'

def edit(path, method, old, new):
    text = path.read_text()
    start = text.index(method)
    end = text.index('.end method', start)
    body = text[start:end]
    assert body.count(old) == 1, (method,old)
    path.write_text(text[:start] + body.replace(old,new) + text[end:])

def before(method, anchor, instruction):
    edit(activity, method, anchor, instruction + '\n\n' + anchor)

# The ring extends beyond the child. Allow both morning rows to draw it.
morning = '.method morning('
for row in ['v12', 'v11']:
    anchor = f'    invoke-virtual {{{row}, v9}}, Landroid/widget/LinearLayout;->setOrientation(I)V'
    edit(scene, morning, anchor, anchor + f'''
    invoke-virtual {{{row}, v9}}, Landroid/widget/LinearLayout;->setClipChildren(Z)V
    invoke-virtual {{{row}, v9}}, Landroid/widget/LinearLayout;->setClipToPadding(Z)V''')
edit(scene, '.method private pill(', 'const v2, 0x73e6c8ff', 'const v2, -0x3b4a01')
edit(scene, '.method private pill(', 'const/high16 v6, 0x41000000    # 8.0f',
     'const/high16 v6, 0x40c00000    # 6.0f')

# Remove the old fixed-order legend from the row header.
text = scene.read_text()
start = text.index('    .line 166\n', text.index(morning))
end = text.index('    .line 167\n', start)
scene.write_text(text[:start]+text[end:])

add = '    invoke-interface {v0, v2}, Ljava/util/List;->add(Ljava/lang/Object;)Z'
for method, anchor, card, app in [
    ('eveningCards',add,'v2','v1'),
    ('shortcut','    return-object v5','v5','p1'),
    ('mediaCard','    return-object v4','v4','v1')]:
    before('.method private '+method+'(',anchor,
           f'    invoke-static {{{card}, {app}}}, {usage}->app(Ljava/lang/Object;Landroid/content/pm/ResolveInfo;)V')
before('.method private dayCards(',add,f'    invoke-static {{v2}}, {usage}->disk(Ljava/lang/Object;)V')
before('.method private toshibaResumeCard(', '    invoke-static {v5, v0}, Lru/vida/launcher/Poster;->register',
       f'    invoke-static {{v5}}, {usage}->disk(Ljava/lang/Object;)V')
before('.method private diskTile(', '    return-object v0',
       f'    invoke-static {{v0, p3}}, {usage}->file(Ljava/lang/Object;Lru/vida/launcher/UsbVideos$Video;)V')
for method in ['dayCards','eveningCards']:
    before('.method private '+method+'(', '    return-object v0',
           f'    invoke-static {{p0, v0}}, {usage}->sort({context}Ljava/util/List;)V')
before('.method private morning(', '    return-object v6', f'''    iget-object v0, v6, {model}->tiles:Ljava/util/List;
    invoke-static {{p0, v0}}, {usage}->sort({context}Ljava/util/List;)V''')
before('.method private launch(', '    :cond_1\n    return-void',
       f'    invoke-static {{p0, v1}}, {usage}->launched({context}Ljava/lang/String;)V')
before('.method private playUsbVideo(', '    return-void',
       f'    invoke-static {{p0, p1}}, {usage}->played({context}Landroid/content/Intent;)V')
before('.method synthetic lambda$dayCards$0', '    return-void',
       f'    invoke-static {{p0}}, {usage}->openedDisk({context})V')
