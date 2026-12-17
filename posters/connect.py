import sys
from pathlib import Path

base = Path('app/build/posters/base')
source = base / 'smali/ru/vida/launcher'

def insert(path, anchor, addition, method=''):
    text = path.read_text()
    index = text.index(anchor, text.index(method))
    path.write_text(text[:index] + addition + '\n' + text[index:])

insert(base / 'AndroidManifest.xml', '    <uses-permission', '    <uses-permission android:name="android.permission.INTERNET"/>')
config = base / 'apktool.yml'
version = int(sys.argv[1])
config.write_text(config.read_text()
                  .replace('versionCode: 34', f'versionCode: {version}')
                  .replace('versionName: 0.34', f'versionName: 0.{version}'))
insert(source / 'MainActivity.smali', '    .line 617\n    return-object v5', '''
    iget-object v0, v4, Lru/vida/launcher/UsbVideos$Video;->folder:Ljava/lang/String;
    invoke-static {v5, v0}, Lru/vida/launcher/Poster;->register(Ljava/lang/Object;Ljava/lang/String;)V
''', '.method private toshibaResumeCard(')
insert(source / 'SceneView.smali', '    return-object v0', '''
    invoke-static {v0, p1}, Lru/vida/launcher/Poster;->bind(Landroid/widget/LinearLayout;Ljava/lang/Object;)V
''', '.method private card(')

# Use one title size for every scene card, including the Toshiba poster.
scene = source / 'SceneView.smali'
text = scene.read_text()
start = text.index('.method private card(')
end = text.index('.end method', start)
card = text[start:end]
old_size = 'const/high16 v7, 0x41e00000    # 28.0f'
assert card.count(old_size) == 1
card = card.replace(old_size, 'const/high16 v7, 0x41b80000    # 23.0f')
action_size = 'const/high16 v6, 0x41600000    # 14.0f'
assert card.count(action_size) == 1
card = card.replace(action_size, 'const/high16 v6, 0x41300000    # 11.0f')
# Preserve vertical padding and use 16 design units on both sides.
padding = '    invoke-virtual {v0, v1, v3, v4, v2}, Landroid/widget/LinearLayout;->setPadding(IIII)V'
assert card.count(padding) == 1
card = card.replace(padding, """    iget-object v5, p0, Lru/vida/launcher/SceneView;->ui:Lru/vida/launcher/Ui;
    const/high16 v1, 0x41800000    # 16.0f
    invoke-virtual {v5, v1}, Lru/vida/launcher/Ui;->px(F)I
    move-result v1
    invoke-virtual {v0, v1, v3, v1, v2}, Landroid/widget/LinearLayout;->setPadding(IIII)V""")
scene.write_text(text[:start] + card + text[end:])

activity = source / 'MainActivity.smali'
text = activity.read_text()
start = text.index('.method static constructor <clinit>')
end = text.index('    sput-object v0, Lru/vida/launcher/MainActivity;->SHORTCUTS',start)
shortcuts = text[start:end].replace('const/4 v0, 0x3', 'const/4 v0, 0x4', 1)
shortcuts += '''
    const-string v1, "tv.twitch.android.app"
    const-string v2, "twitch"
    filled-new-array {v2, v1, v2}, [Ljava/lang/String;
    move-result-object v1
    const/4 v2, 0x3
    aput-object v1, v0, v2

'''
activity.write_text(text[:start] + shortcuts + text[end:])
twitch_card = '''
    const-string v1, "twitch"
    const-string v2, "Прямые эфиры"
    invoke-direct {p0, v1, v2}, Lru/vida/launcher/MainActivity;->shortcut(Ljava/lang/String;Ljava/lang/String;)Lru/vida/launcher/SceneView$Card;
    move-result-object v1
    invoke-static {v0, v1}, Lru/vida/launcher/MainActivity;->addCard(Ljava/util/List;Lru/vida/launcher/SceneView$Card;)V
'''
for method in ('dayCards', 'eveningCards'):
    insert(activity, '    return-object v0', twitch_card, f'.method private {method}(')

text = scene.read_text()
start = text.index('    .line 116\n')
end = text.index('    .line 117\n', start)
text = text[:start] + text[end:]
titles = Path(__file__).with_name('evening.txt').read_text().splitlines()
assert len(titles) == len({title.strip().casefold() for title in titles if title.strip()}) == 100
(base / 'assets').mkdir(exist_ok=True)
(base / 'assets/evening.txt').write_text('\n'.join(titles))
start = text.index('    if-eqz p2, :cond_0', start)
end = text.index('    :goto_0', start)
text = text[:start] + '''    iget-object p2, p0, Lru/vida/launcher/SceneView;->context:Landroid/content/Context;
    invoke-static {p2}, Lru/vida/launcher/EveningTitles;->next(Landroid/content/Context;)Ljava/lang/String;
    move-result-object p2

''' + text[end:]
pos = text.index('    .line 119', start)
text = text[:pos] + '''    invoke-static {p2}, Lru/vida/launcher/EveningTitles;->fit(Landroid/widget/TextView;)V

''' + text[pos:]
# Fit six cards in the original row width (6 × 185 + 5 × 14).
start = text.index('    .line 268\n')
end = text.index('    :goto_2',start)
row = text[start:end].replace('    const/16 v1, 0xd2', '''    const/4 v2, 0x6
    if-lt v1, v2, :five_cards
    const/16 v1, 0xb9
    goto :goto_1
    :five_cards
    const/16 v1, 0xd2''').replace('    const/high16 v2, 0x41a00000', '''    const/16 v2, 0xb9
    if-ne v1, v2, :normal_gap
    const/high16 v2, 0x41600000
    goto :goto_2
    :normal_gap
    const/high16 v2, 0x41a00000''')
scene.write_text(text[:start] + row + text[end:])

twitch = Path(__file__).with_name('brand_twitch.png')
(base / 'res/drawable-nodpi/brand_twitch.png').write_bytes(twitch.read_bytes())
insert(base / 'res/values/public.xml', '</resources>',
       '    <public type="drawable" name="brand_twitch" id="0x7f010011" />')
insert(activity, '    .line 1313', '''
    const-string v0, "tv.twitch.android.app"
    invoke-virtual {v0, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :other_icons
    const v0, 0x7f010011
    return v0
    :other_icons
''', '.method private static customAppIcon(')

insert(scene, '    .line 179\n', '''
    iget-object v1, v7, Lru/vida/launcher/SceneView$Morning;->episode:Ljava/lang/String;
    iget-object v2, v7, Lru/vida/launcher/SceneView$Morning;->series:Ljava/lang/String;
    iget v3, v7, Lru/vida/launcher/SceneView$Morning;->position:I
    iget v4, v7, Lru/vida/launcher/SceneView$Morning;->duration:I
    invoke-static {v8, v1, v2, v3, v4}, Lru/vida/launcher/MorningArt;->bind(Landroid/widget/LinearLayout;Ljava/lang/String;Ljava/lang/String;II)V
''', '.method morning(')

insert(activity, '    new-instance v5, Lru/vida/launcher/MainActivity$$ExternalSyntheticLambda24;', '''
    invoke-static {v3}, Lru/vida/launcher/Poster;->tileTitle(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v3
''', '.method private diskTile(')
