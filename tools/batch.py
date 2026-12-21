import subprocess,tempfile
from pathlib import Path
root=Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as d:
    subprocess.run(['javac','-d',d,'tools/BatchTest.java','app/src/main/java/com/nexvary/mc/Jpeg.java'],cwd=root,check=True)
    subprocess.run(['java','-Duser.language=en','-Duser.country=US','-cp',d,'com.nexvary.mc.BatchTest',d],cwd=root,check=True)
