"""Extract only browser resources, never WEB-INF or authenticated HTML pages."""
import re
import sys
import zipfile
from pathlib import Path

PUBLIC = re.compile(
    r"index\.html|(?:index|home-api)\.js|modules/(?:public/(?:guide|features|error)|auth/(?:login|register))\.html"
    r"|(?:shared|admin|modules)/[A-Za-z0-9/_-]+(?:\.[A-Za-z0-9_-]+)*\.(?:js|css|glb|jpg|jpeg|png|webp|svg|woff2?)"
)


def extract(path, directory):
    directory.mkdir(parents=True, exist_ok=False)
    with zipfile.ZipFile(path) as bundle:
        for name in bundle.namelist():
            if PUBLIC.fullmatch(name):
                target = directory / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(bundle.read(name))
    for required in ["index.html", "modules/auth/login.html", "shared/vendor/jquery.min.js", "shared/styles/app.css",
                     "shared/components/landing-motion.js", "shared/assets/cookie.glb", "shared/assets/front-cookie.png",
                     "shared/assets/back-cookie.png", "shared/assets/wildcrumb-landscape.webp"]:
        if not (directory / required).is_file():
            raise ValueError("Missing resource " + required)
    home = (directory / "index.html").read_text(encoding="utf-8")
    for component in ('id="landing-cookie-canvas"', 'shared/components/landing-motion.js', 'shared/styles/landing.css'):
        if component not in home:
            raise ValueError("Original 3D cookie entry missing: " + component)
    if (directory / "shared/assets/cookie.glb").read_bytes()[:4] != b"glTF":
        raise ValueError("Invalid 3D cookie model")


if __name__ == "__main__":
    extract(Path(sys.argv[1]), Path(sys.argv[2]))
