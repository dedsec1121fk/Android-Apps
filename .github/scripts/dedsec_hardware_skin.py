"""Presentation-only adaptation of the pinned Settings.py desktop."""
CSS = """
/* DedSec Hardware: matching website and Android shell. */
body.dedsec-hardware{--ds-bg:#060606;--ds-panel:#101010;--ds-frame:#252525;--ds-ink:#fff;--ds-muted:#d4d4d4;--ds-accent:#c99ef1;--ds-line:#c99ef1;--bg:var(--ds-bg)!important;--panel:var(--ds-panel)!important;--panel-alt:var(--ds-frame)!important;--menu-solid:var(--ds-panel)!important;--text:var(--ds-ink)!important;--muted:var(--ds-muted)!important;--border:var(--ds-line)!important;--cyan:var(--ds-accent)!important;--purple:var(--ds-accent)!important;--hover-border:var(--ds-line)!important;background-color:var(--ds-bg)!important;color:var(--ds-ink)!important}
body.dedsec-hardware.appearance-light{--ds-bg:#fff;--ds-panel:#f4f4f4;--ds-frame:#e6e6e6;--ds-ink:#080808;--ds-muted:#444;--ds-line:#9870ba}
body.dedsec-hardware::before{background:none!important;backdrop-filter:none!important}
body.dedsec-hardware #app{background-image:none!important}
body.dedsec-hardware :is(.topbar,.screen,.xp-taskbar,.xp-start-menu,.xp-quick-panel,.xp-start-user,.xp-start-footer,.xp-tray,.dock,.desktop-widget,.panel,.card,.modal,.dialog,.toolbar,.action-center,.login-panel){background:var(--ds-panel)!important;color:var(--ds-ink)!important;border-color:var(--ds-line)!important;border-radius:3px!important;box-shadow:none!important;backdrop-filter:none!important}
body.dedsec-hardware :is(.screen-header,.xp-taskbar,.xp-start-user,.topbar,.dock){background:var(--ds-frame)!important;color:var(--ds-ink)!important;border-color:var(--ds-line)!important}
body.dedsec-hardware :is(.screen-header,.xp-start-user,.topbar){border-bottom:1px solid var(--ds-line)!important;background-image:linear-gradient(135deg,var(--ds-frame) 0 91%,var(--ds-accent) 91% 93%,var(--ds-frame) 93% 95%,var(--ds-accent) 95% 97%,var(--ds-frame) 97%)!important}
body.dedsec-hardware :is(.screen-title,.xp-start-user,.sidebar-brand,.xp-start-btn){color:var(--ds-ink)!important;font-weight:800!important;letter-spacing:.025em;text-shadow:none!important}
body.dedsec-hardware :is(.btn,.xp-shell-btn,.xp-start-btn,.xp-start-search,.xp-task-btn,.nav-btn,.dock-btn,.window-btn,.xp-window-btn){background:var(--ds-panel)!important;color:var(--ds-ink)!important;border:1px solid var(--ds-line)!important;border-radius:3px!important;box-shadow:none!important;text-shadow:none!important}
body.dedsec-hardware :is(.btn,.xp-shell-btn,.xp-start-btn,.xp-task-btn,.nav-btn,.dock-btn):is(:hover,:focus-visible,.active,.primary){background:var(--ds-accent)!important;color:#080808!important}
body.dedsec-hardware :is(.xp-start-logo i){background:var(--ds-accent)!important;box-shadow:none!important}
body.dedsec-hardware :is(.topbar,.screen,.xp-start-menu,.xp-quick-panel)::before{background:none!important;box-shadow:none!important}
body.dedsec-hardware :is(.subtle,.muted){color:var(--ds-muted)!important}
body.dedsec-hardware :is(.desktop-shortcut,.xp-desktop-icon,.desktop-app,.dock-icon) :is(svg,.app-icon,.icon){color:var(--ds-accent)!important}
body.dedsec-hardware :is(.xp-taskbar,.screen-header,.topbar) svg{color:var(--ds-accent)}
body.dedsec-hardware :is(.pro-office-window .screen-header,.pro-statusbar,.pro-ribbon-tabs){background:var(--ds-frame)!important;color:var(--ds-ink)!important;border-color:var(--ds-line)!important}
body.dedsec-hardware :is(button,input,select,textarea,a):focus-visible{outline:2px solid var(--ds-line)!important;outline-offset:2px}
/* Reference hardware plate geometry; no expensive backdrop filters. */
body.dedsec-hardware{--ds-cut:polygon(9px 0,calc(100% - 9px) 0,100% 9px,100% calc(100% - 9px),calc(100% - 9px) 100%,9px 100%,0 calc(100% - 9px),0 9px);--ds-rail:linear-gradient(165deg,#77777b,#353539 12%,#18181a 35%,#414145 75%,#77777b)}
body.dedsec-hardware.appearance-light{--ds-rail:linear-gradient(165deg,#999,#e6e6e6 15%,#c7c7c7 75%,#999)}
body.dedsec-hardware :is(.screen-header,.xp-start-user,.topbar,.xp-taskbar,.dock){background-image:var(--ds-rail)!important;border:1px solid var(--ds-line)!important;box-shadow:inset 0 0 0 3px var(--ds-frame)!important}
body.dedsec-hardware :is(.screen-title,.xp-start-user,.sidebar-brand){font-weight:900!important;letter-spacing:-.025em!important}
body.dedsec-hardware :is(.btn,.xp-shell-btn,.xp-start-btn,.xp-task-btn,.nav-btn,.dock-btn,.window-btn,.xp-window-btn){clip-path:var(--ds-cut)!important;background-image:linear-gradient(135deg,var(--ds-accent) 0 7px,transparent 7px),linear-gradient(315deg,var(--ds-accent) 0 7px,transparent 7px)!important;border:1px solid var(--ds-line)!important}
body.dedsec-hardware :is(.btn,.xp-shell-btn,.xp-start-btn,.xp-task-btn,.nav-btn,.dock-btn):is(:hover,:focus-visible,.active,.primary){background:var(--ds-accent)!important;color:#080808!important}
body.dedsec-hardware :is(.screen,.xp-start-menu,.xp-quick-panel,.desktop-widget,.modal,.dialog){border:1px solid var(--ds-line)!important;box-shadow:inset 0 0 0 3px var(--ds-frame)!important}
body.dedsec-hardware :is(.desktop-shortcut,.xp-desktop-icon,.desktop-app){padding:5px!important;border:1px solid var(--ds-line)!important;background:linear-gradient(135deg,var(--ds-accent) 0 7px,transparent 7px),linear-gradient(315deg,var(--ds-accent) 0 7px,transparent 7px),var(--ds-panel)!important;clip-path:var(--ds-cut)!important}

"""
def apply(source):
    def replace(old,new,count=1):
        nonlocal source
        if source.count(old)!=count:
            raise ValueError("DedSec OS skin anchor changed: "+old[:80])
        source=source.replace(old,new)
    start=source.index('INDEX_HTML = r"""')
    end=source.index('</style>',start)
    source=source[:end]+CSS+source[end:]
    replace("      var appearance=currentAppearance(config);\n      document.body.classList.toggle('appearance-light'", "      var appearance=currentAppearance(config);\n      document.body.classList.toggle('dedsec-hardware',(config.terminal_theme||'dedsec')==='dedsec'&&!config.accent_color);\n      document.body.classList.toggle('appearance-light'")
    replace("      dedsec:{name:'DedSec Purple',image:'radial-gradient(circle at 18% 18%,rgba(205,147,255,.52),transparent 30%),radial-gradient(circle at 82% 14%,rgba(87,214,255,.28),transparent 27%),linear-gradient(145deg,#09050f,#05050b 55%,#130820)',size:'cover',repeat:'no-repeat'},","      dedsec:{name:'DedSec Hardware',image:'linear-gradient(135deg,#060606 0%,#060606 89%,#252525 89%,#252525 100%)',size:'cover',repeat:'no-repeat'},")
    replace("name:'DedSec Purple',sub:'Purple · glass · neon',theme:'dedsec',appearance:'dark',wallpaper:'builtin:dedsec',icon_pack:'dedsec',icon_shape:'rounded',window_style:'glass',taskbar_style:'floating',font_family:'system',sound_scheme:'dedsec',panel_opacity:.84,glass_blur:18","name:'DedSec Hardware',sub:'Black · white · lavender',theme:'dedsec',appearance:'dark',wallpaper:'builtin:dedsec',icon_pack:'dedsec',icon_shape:'square',window_style:'modern',taskbar_style:'modern',font_family:'system',sound_scheme:'dedsec',panel_opacity:1,glass_blur:0")
    replace("linear-gradient(180deg, #5aa7f0 0%, #91cdf7 57%, #67b34c 57%, #3c8f31 100%)","linear-gradient(135deg,#060606 0%,#060606 89%,#252525 89%,#252525 100%)")
    replace("    'wallpaper': '',\n    'wallpaper_name': '',","    'wallpaper': 'builtin:dedsec',\n    'wallpaper_name': 'DedSec Hardware',")
    replace("    'icon_pack': 'xp',\n    'icon_shape': 'rounded',","    'icon_pack': 'dedsec',\n    'icon_shape': 'square',")
    replace("    'window_style': 'xp',\n    'taskbar_style': 'xp',","    'window_style': 'modern',\n    'taskbar_style': 'modern',")
    replace("    'panel_opacity': 0.88,\n    'glass_blur': 14,","    'panel_opacity': 1.0,\n    'glass_blur': 0,")
    old="dedsec: { bg: '#000000', fg: '#f5f7ff', accent: '#cd93ff', purple: '#cd93ff', border: 'rgba(205,147,255,0.50)', panel: 'rgba(18,18,30,0.52)', panelAlt: 'rgba(14,14,24,0.58)', menu: 'rgba(10,10,18,0.94)', holo1: 'rgba(216,170,255,0.18)', holo2: 'rgba(255,198,122,0.10)', holo3: 'rgba(255,169,214,0.10)', holo4: 'rgba(255,255,255,0.05)', hover: 'rgba(87,214,255,0.35)', bgMain: '#04050a' }"
    new="dedsec: { bg: '#060606', fg: '#ffffff', accent: '#c99ef1', purple: '#c99ef1', border: '#c99ef1', panel: '#101010', panelAlt: '#252525', menu: '#101010', holo1: 'transparent', holo2: 'transparent', holo3: 'transparent', holo4: 'transparent', hover: '#c99ef1', bgMain: '#060606' }"
    replace(old,new,2)
    compile(source,'dedsec_os_original.py','exec')
    return source
