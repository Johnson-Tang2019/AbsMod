"""Check the self-contained calculator and its 1.21.1 server constants without opening a world."""
from html.parser import HTMLParser
import json
from pathlib import Path
import re
from shutil import which
from subprocess import run
import unittest


HERE = Path(__file__).resolve().parent
HTML = (HERE / "bond_planner.html").read_text(encoding="utf-8")
NODE = which("node")
JS, = re.findall(r'<script id="bond-math">(.+?)</script>', HTML, re.S)
UI, = re.findall(r'<script id="bond-ui">(.+?)</script>', HTML, re.S)


class Elements(HTMLParser):
    def __init__(self):
        super().__init__()
        self.tags = []

    def handle_starttag(self, tag, attrs):
        self.tags.append((tag, dict(attrs)))


class BondPlannerTest(unittest.TestCase):
    def test_offline_and_localized(self):
        parser = Elements()
        parser.feed(HTML)
        ids = [a["id"] for _, a in parser.tags if "id" in a]
        self.assertEqual(len(ids), len(set(ids)))
        for tag, attr in parser.tags:
            self.assertNotIn(tag, ("iframe", "object", "embed", "form", "canvas", "img", "svg", "link"))
            self.assertFalse({"src", "poster", "srcset", "action", "formaction"} & set(attr))
            if "href" in attr:
                self.assertEqual(tag, "a")
        self.assertEqual({a["href"] for tag, a in parser.tags if tag == "a"},
                         {"Start-Here.html", "@@SOLO@@#p10", "@@SOLO@@#p11", "@@SOLO@@#p73",
                          "@@SOLO@@#p60", "@@SOLO@@#q6B3C47D1AA6174D9"})
        self.assertEqual(set(re.findall(r"@@\w+@@", HTML)), {"@@SOLO@@", "@@VERSION@@"})
        self.assertGreater(sum("data-en" in a for _, a in parser.tags), 52)
        self.assertIn("Microsoft YaHei", HTML)
        self.assertIn("试玩值", HTML)
        self.assertIn("Playtest", HTML)
        self.assertNotRegex(HTML, r"https?://|@import|localStorage|sessionStorage|fetch\(|XMLHttpRequest|FileReader|showOpenFilePicker")
        self.assertIn("default-src 'none'", HTML)

    def evaluate(self, code):
        if not NODE:
            self.skipTest("Node.js is required for JavaScript checks")
        output = run([NODE, "-"], input=JS + '\nconst assert=require("node:assert/strict");\n' + code,
                     encoding="utf-8", capture_output=True, timeout=25)
        self.assertEqual(output.returncode, 0, output.stderr)
        return output.stdout

    def test_live_route_and_cost_tables(self):
        root = next((p for p in HERE.parents if (p / "common/src/minecraft1211/java").is_dir()), None)
        if root is None:
            self.skipTest("Run inside the source checkout for server comparisons")
        source = root / "common/src/minecraft1211/java/com/abyssredemption/absmod/spirit"
        menu = (source / "ResonanceMenu.java").read_text(encoding="utf-8")
        limits = (source / "BladeAffection.java").read_text(encoding="utf-8")
        current = json.loads(self.evaluate("console.log(JSON.stringify(routes))"))
        for route, prefix, pattern in (
            ("normal", "costs(int target)", r"AFFECTION\s*=\s*\{([\d, ]+)\}"),
            ("dark", "costs(BladeRoute route,int target)", r"new int\[\]\s*\{([\d, ]+)\}\[target\]"),
        ):
            requirements = list(map(int, re.search(pattern, menu)[1].split(",")))[2:]
            body = menu.split(prefix, 1)[1].split("default ->", 1)[0]
            costs = {int(n): {name.lower(): int(q) for name, q in re.findall(
                r"new Cost\(Items\.(\w+),\s*(\d+)\)", row)}
                for n, row in re.findall(r"case\s+(\d+)\s*->\s*List.of\(([^;]+)\);", body)}
            self.assertEqual(current[route], [[v, costs[i]] for i, v in enumerate(requirements, 2)])
            self.assertEqual(len(costs), len(current[route]))
            for _, goods in current[route]:
                for name in goods:
                    self.assertRegex(UI, rf'\b{name}:\["[^"]+","[^"]+"\]')
        for name, value in (("MAX_AFFECTION", 300), ("DAILY_FOLLOW_LIMIT", 4), ("DAILY_COMBAT_LIMIT", 4)):
            self.assertRegex(limits, rf"{name}\s*=\s*{value};")
        for pattern in ("walking>=6000", "hits>=10", "distanceToSqr(owner)>256", "walking()+10"):
            self.assertIn(pattern, limits.replace(" ", ""))

    def test_example_and_fresh_day(self):
        self.evaluate("""
const r=calculate(example);
assert.equal(r.gap,15);
assert.equal(r.spent,2);
assert.deepEqual(r.days.map(d=>d.end),[11,17,23,25]);
assert.deepEqual(r.days.map(d=>d.cod),[0,1,1,0]);
assert.equal(r.days[0].quota,2);
assert.equal(r.days[0].shortWalk,true);
assert.equal(r.days[0].walkLimit,0);
assert.equal(r.days[0].gain,1);
assert.deepEqual(r.days[0].steps.map(s=>s.kind),["bath"]);
assert.deepEqual(nextDay(example),{...fresh,stage:2,bond:10,fish:2,pool:true});
assert.deepEqual(calculate({...fresh,route:"dark",stage:8}),{status:"max"});
assert.deepEqual(calculate({...fresh,stage:9}),{status:"max"});
assert.equal(calculate({...fresh,stage:8,bond:250}).mirror,true);
assert.equal(calculate({...fresh,stage:8,bond:250,mirror:true}).mirror,false);
assert.equal(calculate({...fresh,route:"dark",stage:7,bond:100}).status,"met");
assert.equal(calculate({...fresh,bond:9.9}).gap,.1);
assert.equal(calculate({...fresh,bond:9.9}).days[0].end,10.9);
assert.equal(calculate({...fresh,stage:2,bond:24,talk:true,fish:1,pool:true}).spent,0);
assert.equal(calculate({...fresh,stage:2,bond:24,talk:true,fish:1,pool:false}).days[0].end,26);
for(const owner of ["new","unknown"]) {
 const result=calculate({...example,owner});
 assert.equal(result.status,owner);
 assert.ok(!result.days);
}
""")

    def test_daily_budgets_and_calendar(self):
        self.evaluate("""
const first=v=>calculate({...fresh,...v}).days[0];
assert.equal(first({}).quota,8);
assert.equal(first({peaceful:false}).quota,12);
assert.equal(first({peaceful:false,combat:3,hitLeft:1}).targets,1);
assert.equal(first({peaceful:false,combat:0,hitLeft:1}).targets,31);
assert.equal(first({peaceful:true,combat:2,hitLeft:1}).targets,0);
assert.equal(first({left:301}).walkLimit,0);
assert.equal(first({left:302}).walkLimit,1);
assert.equal(first({left:1200,pace:4}).walkLimit,3);
assert.equal(first({left:1200,pace:4,walkLeft:298}).walkLimit,4);
assert.equal(first({left:5}).shortBath,true);
assert.equal(first({left:6}).shortBath,false);
assert.equal(first({left:0,fish:6,pool:true}).gain,0);
assert.equal(first({clock:"cycle",left:0,follow:3,walkLeft:1}).walkLimit,0);
for(const clock of ["paused","rewound"]) {
 const r=calculate({...fresh,clock,pace:4,left:0,fish:4,pool:true});
 assert.equal(r.days.length,1);
 assert.equal(r.days[0].gain,8);
 assert.equal(r.remaining,2);
}
for(const data of [{route:"dark",stage:9},{stage:0},{stage:1.1},{bond:301},{bond:2.01},{bond:NaN},
 {left:1201},{left:-1},{left:""},{follow:5},{combat:-1},{hitLeft:0},{walkLeft:301},{fish:1.5},
 {clock:"missing"},{owner:"borrowed"},{peaceful:0},{route:"constructor"}]) assert.ok(calculate({...fresh,...data}).error);
""")

    def test_forecast_never_spends_an_extra_cod_or_rolls_over_partial_points(self):
        self.evaluate("""
let cases=0;
for(const route of ["normal","dark"])for(let stage=1;stage<=routes[route].length;stage++)
for(const fish of [0,1,4,99])for(const left of [0,5,15,81,300,301,302,900,1200])
for(const pace of [0,1,2,3,4])for(const follow of [0,1,3,4])for(const pool of [false,true]) {
 const v={...fresh,route,stage,fish,left,pace,follow,pool,bond:routes[route][stage-1][0]-.1-8,
   talk:follow>0,gift:follow===3,bath:follow===1,combat:2,walkLeft:23,peaceful:false};
 v.bond=Math.max(0,Math.round(v.bond*10)/10);
 const r=calculate(v);
 assert.ok(!r.error);
 let stock=fish,current=v.bond;
 for(const [i,d] of r.days.entries()) {
  const kinds=d.steps.map(s=>s.kind);
  assert.equal(kinds.length,new Set(kinds).size);
  assert.equal(kinds.includes("gift"),d.cod===1);
  assert.ok(stock>=d.cod && d.cod<=1);
  assert.ok(d.walks<=d.walkLimit && d.walks<=Math.max(0,pace-(i?0:follow)));
  if(!i){
   if(v.talk)assert.ok(!kinds.includes("talk"));
   if(v.gift)assert.ok(!kinds.includes("gift"));
   if(v.bath)assert.ok(!kinds.includes("bath"));
  }
  if(!pool)assert.ok(!kinds.includes("bath"));
  const move=d.steps.find(s=>s.kind==="walk");
  if(move)assert.equal(move.seconds,(i?300:23)+.5+(move.points-1)*300);
  if(d.steps.length)assert.ok(11+d.steps.reduce((a,s)=>a+s.seconds,0)<=(i?1200:left));
  assert.ok(d.gain<=d.quota && d.gain===d.steps.reduce((a,s)=>a+s.points,0));
  stock-=d.cod;
  current=Math.round((current+d.gain)*10)/10;
  assert.equal(current,d.end);
 }
 assert.equal(r.spent,fish-stock);
 assert.ok(current>=r.threshold && r.remaining===0);
 cases++;
}
assert.equal(cases,21600);
""")


if __name__ == "__main__":
    unittest.main()
