from pathlib import Path

source = Path('app/build/posters/base/smali/ru/vida/launcher')
activity = source / 'MainActivity.smali'
text = activity.read_text()
owner = 'Lru/vida/launcher/MainActivity;'
cache = 'Lru/vida/launcher/HomeCache;'

def replace(method, old, new):
    global text
    start = text.index(method)
    end = text.index('.end method', start)
    body = text[start:end]
    assert body.count(old) == 1, (method, old)
    text = text[:start] + body.replace(old, new) + text[end:]

# Keep the quick preview separate from the live file browser and player list.
field = '.field private usbVideos:Ljava/util/List;'
text = text.replace(field, field + '\n.field private eveningVideos:Ljava/util/List;')
start = text.index('.method private toshibaResumeCard(')
end = text.index('.end method', start)
text = text[:start] + text[start:end].replace('->usbVideos:', '->eveningVideos:') + text[end:]
resume = '.method protected onResume()'
refresh = f'    invoke-direct {{p0}}, {owner}->refreshAppList()V'
render = f'    invoke-direct {{p0}}, {owner}->renderScene()V'
replace(resume, refresh, '')
replace(resume, render, '')
# Render before the clock checks for scene changes, avoiding a second cold render.
anchor = '    invoke-super {p0}, Landroid/app/Activity;->onResume()V'
replace(resume, anchor, anchor + f'''
    iget-object v0, p0, {owner}->eveningVideos:Ljava/util/List;
    if-nez v0, :preview_ready
    invoke-static {{p0}}, {cache}->restore(Landroid/content/Context;)Ljava/util/List;
    move-result-object v0
    iput-object v0, p0, {owner}->eveningVideos:Ljava/util/List;
    :preview_ready
{render}
''')
show = '.method private showAllApps()'
replace(show, '    .locals 3', '    .locals 3\n' + refresh)
replace('.method private appIcon(', f'invoke-virtual {{p0, v0}}, {owner}->getDrawable(I)Landroid/graphics/drawable/Drawable;',
        f'invoke-static {{p0, v0}}, {cache}->icon(Landroid/content/Context;I)Landroid/graphics/drawable/Drawable;')

update = '.method private updateUsbSuggestion('
replace(update, '    .locals 0', '    .locals 3')
replace(update, render, f'''    iget-object v0, p0, {owner}->eveningVideos:Ljava/util/List;
    iput-object p1, p0, {owner}->eveningVideos:Ljava/util/List;
    if-eqz v0, :redraw
    invoke-static {{p0, v0, p1}}, {cache}->changed(Landroid/content/Context;Ljava/util/List;Ljava/util/List;)Z
    move-result v0
    iget-object v1, p0, {owner}->currentScene:Lru/vida/launcher/Scene;
    sget-object v2, Lru/vida/launcher/Scene;->DAY:Lru/vida/launcher/Scene;
    if-eq v1, v2, :unchanged
    sget-object v2, Lru/vida/launcher/Scene;->EVENING:Lru/vida/launcher/Scene;
    if-ne v1, v2, :redraw
    if-eqz v0, :unchanged
    :redraw
{render}
    :unchanged''')

# Schedule video after the initial UI work. A prepared player resumes immediately.
replace('.method private scheduleVideoBackground()', '    const-wide/16 v2, 0xfa', '''    iget-object v2, p0, Lru/vida/launcher/MainActivity;->video:Lru/vida/launcher/VideoBackground;
    invoke-virtual {v2}, Lru/vida/launcher/VideoBackground;->resumeDelay()J
    move-result-wide v2''')
activity.write_text(text)
video = source / 'VideoBackground.smali'
video.write_text(video.read_text() + '''
.method resumeDelay()J
    .locals 2
    iget-object v0, p0, Lru/vida/launcher/VideoBackground;->player:Landroid/media/MediaPlayer;
    if-eqz v0, :cold
    const-wide/16 v0, 0x0
    return-wide v0
    :cold
    const-wide/16 v0, 0x1f4
    return-wide v0
.end method
''')

# The MediaPlayer exists while prepareAsync is still pending.
text = video.read_text().replace('.field private wanted:Z', '.field private wanted:Z\n.field private prepared:Z')
player = 'Lru/vida/launcher/VideoBackground;'
replace('.method private prepare()', '    invoke-virtual {v2}, Landroid/media/MediaPlayer;->prepareAsync()V',
        f'''    const/4 v0, 0x0
    iput-boolean v0, p0, {player}->prepared:Z
    invoke-virtual {{v2}}, Landroid/media/MediaPlayer;->prepareAsync()V''')
replace('.method synthetic lambda$prepare$1$', '    .line 61', f'''    iget-object v0, p0, {player}->player:Landroid/media/MediaPlayer;
    if-ne v0, p1, :cond_0
    const/4 v0, 0x1
    iput-boolean v0, p0, {player}->prepared:Z''')
replace('.method play()', '    if-eqz v0, :cond_0', f'''    if-eqz v0, :cond_0
    iget-boolean v0, p0, {player}->prepared:Z
    if-eqz v0, :cond_1''')
replace('.method pause()', '    .line 37', f'''    iget-boolean v0, p0, {player}->prepared:Z
    if-eqz v0, :cond_0''')
video.write_text(text)
