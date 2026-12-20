from pathlib import Path
import struct,json
with open("build/fixtures/assets/speech74.dat","wb") as out:
 for row in json.loads(Path("voices74.json").read_text()):
  for data in [row["group"].encode(),row["text"].encode(),Path(row["path"]).read_bytes()]:
   out.write(struct.pack(">I",len(data))+data)
