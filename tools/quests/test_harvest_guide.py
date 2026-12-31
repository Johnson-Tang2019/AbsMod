"""Check the offline harvest template and run its real calculation code with local Node.js."""

from html.parser import HTMLParser
from pathlib import Path
import re
from shutil import which
from subprocess import run
import unittest


HTML = Path(__file__).with_name("harvest_guide.html").read_text(encoding="utf-8")
NODE = which("node")


class Elements(HTMLParser):
    def __init__(self):
        super().__init__()
        self.tags = []

    def handle_starttag(self, tag, attrs):
        self.tags.append((tag, dict(attrs)))


class HarvestGuideTest(unittest.TestCase):
    def test_offline_files_and_actions(self):
        parser = Elements()
        parser.feed(HTML)
        tags = parser.tags
        for tag, attrs in tags:
            self.assertNotIn(tag, ("iframe", "object", "embed", "form", "canvas", "svg"))
            if tag == "script":
                self.assertNotIn("src", attrs)
        ids = [attrs["id"] for _, attrs in tags if "id" in attrs]
        self.assertEqual(len(ids), len(set(ids)))
        media = {"media/0.50/" + name + ".png" for name in ("rim", "heart", "blade")}
        pages = {"@@SOLO@@#p" + str(n) for n in (2, 3, 4, 10, 11, 73, 159, 233, 234, 235, 236, 237)}
        pages.add("@@SOLO@@#q3FA472D83CF0C5FF")
        self.assertEqual({a["href"] for tag, a in tags if tag == "a"}, {"Start-Here.html"} | media | pages)
        self.assertEqual({a["src"] for _, a in tags if "src" in a}, media)
        self.assertEqual(set(re.findall(r"@@\w+@@", HTML)), {"@@SOLO@@", "@@VERSION@@"})
        self.assertNotRegex(HTML, r"https?://|@import|localStorage|sessionStorage|fetch\(")
        self.assertIn("Microsoft YaHei", HTML)
        self.assertEqual([a["id"] for t, a in tags if t == "input" and a["type"] == "number"],
                         ["stock", "purple", "purpleFull", "pink", "pinkFull"])
        self.assertIn("副手留 2 片", HTML)
        self.assertIn("offhand", HTML)
        self.assertIn("试玩值", HTML)
        self.assertIn("playtest", HTML)

    def check_math(self, checks):
        script, = re.findall(r'<script id="harvest-math">(.+?)</script>', HTML, re.S)
        result = run([NODE, "-"], input=script + '\nconst assert=require("node:assert/strict");\n' + checks,
                     encoding="utf-8", capture_output=True, timeout=20)
        self.assertEqual(result.returncode, 0, result.stderr)

    @unittest.skipUnless(NODE, "Install Node.js to run the offline arithmetic checks")
    def test_reference_runs_and_limits(self):
        self.check_math("""
const pair = harvest(...examples.pair);
assert.deepEqual([pair.state,pair.trays,pair.taps,pair.shards,pair.cost,pair.balance,pair.minimum],
                 ["ready",2,3,10,8,0,1]);
const single = harvest(...examples.single);
assert.deepEqual([single.trays,single.shards,single.balance],[1,6,1]);
const mixed = harvest(...examples.mixed);
assert.deepEqual([mixed.shards,mixed.crystals,mixed.balance,mixed.minimum],[6,2,0,1]);
for(const bad of ["","-1","1.5","1e2"," 1","1000","NaN","Infinity"])assert.ok(Number.isNaN(count(bad)));
for(const bad of [-1,0.5,1000,NaN,Infinity])assert.equal(harvest(bad,1,0,0,0,false,false).state,"invalid");
assert.equal(harvest(2,1,2,1,0,true,false).state,"subset");
assert.equal(harvest(2,1,0,1,2,true,false).state,"subset");
assert.equal(harvest(1,0,0,1,1,false,false).state,"reserve");
assert.equal(harvest(2,0,0,1,1,false,false).balance,0);
assert.equal(harvest(1,2,1,0,0,true,true).state,"seed");
assert.equal(harvest(999,999,999,0,0,true,true).balance,4987);
assert.equal(harvest(999,0,0,999,999,false,false).crystals,1998);
assert.equal(harvest(999,999,999,999,999,false,false).state,"seed");
""")

    @unittest.skipUnless(NODE, "Install Node.js to run the offline arithmetic checks")
    def test_seeds_already_set_aside_for_another_round(self):
        self.check_math("""
const next = r => r.balance + r.trays; // Stock before planting includes the reserved seeds.
const first = harvest(...examples.pair); // Two offhand shards stay outside the calculation.
assert.equal(next(first), 2);
assert.equal(harvest(next(first),2,1,0,0,false,false).balance, 8);
assert.equal(harvest(next(first),2,0,0,0,false,false).balance, 6);
const plain = stock => harvest(stock,1,0,0,0,false,false);
const one = plain(1), two = plain(next(one)), three = plain(next(two));
assert.deepEqual([one.balance,two.balance,three.balance], [3,6,9]);
assert.equal(harvest(next(two),1,0,0,0,true,true).balance, 1);
const pink = harvest(1,0,0,1,1,false,false);
assert.deepEqual([pink.shards,pink.crystals,pink.state,pink.balance],[0,2,"reserve",-1]);
assert.equal(harvest(next(pink),1,0,0,0,false,false).state, "seed");
""")

    @unittest.skipUnless(NODE, "Install Node.js to run the offline arithmetic checks")
    def test_all_small_plans_against_per_tray_accounting(self):
        self.check_math("""
for(let start=0;start<=14;start++)for(let purple=0;purple<=4;purple++)for(let pink=0;pink<=4;pink++)
for(let brushed=0;brushed<=purple;brushed++)for(let tinted=0;tinted<=pink;tinted++)
for(const heart of [true,false])for(const blade of [true,false]){
 const r=harvest(start,purple,brushed,pink,tinted,heart,blade);
 const trays=purple+pink;
 if(!trays){assert.equal(r.state,"empty");continue}
 if(start<trays){assert.equal(r.state,"seed");assert.equal(r.shards,undefined);continue}
 const cost=(heart?4:0)+(blade?4:0);
 const net=full=>{
  let stock=start;
  for(let i=0;i<trays;i++)stock--;
  for(let i=0;i<purple;i++)stock+=i<full?6:4;
  for(let i=0;i<trays;i++)stock--;
  return stock-cost;
 };
 const remainder=net(brushed);
 assert.equal(r.balance,remainder);
 assert.equal(r.state,remainder+cost<0?"reserve":remainder<0?"craft":"ready");
 assert.equal(r.crystals,2*tinted+(pink-tinted));
 assert.equal(r.taps,3*(brushed+tinted));
 const minimum=Array.from({length:purple+1},(_,n)=>n).find(n=>net(n)>=0);
 if(minimum===undefined)assert.ok(r.minimum>purple);
 else assert.equal(r.minimum,minimum);
}
""")

    @unittest.skipUnless(NODE, "Install Node.js for the calculator tests")
    def test_repeating_trays_plant_once_and_keep_seeded(self):
        self.check_math("""
for(let stock=0;stock<=25;stock++)for(let purple=0;purple<=4;purple++)for(let pink=0;pink<=4;pink++)
for(let tapped=0;tapped<=purple;tapped++)for(let tint=0;tint<=pink;tint++)
for(const heart of [true,false])for(const blade of [true,false])for(const extra of [0,8]){
 const plan=harvest(stock,purple,tapped,pink,tint,heart,blade);
 let left=stock-purple-pink, rounds=null;
 const needed=4*(+heart + +blade)+extra;
 if(left>=0&&purple+pink>0){
  for(let i=1;i<=20;i++){
   left+=6*tapped+4*(purple-tapped);
   left-=purple+pink;
   if(left<0)break;
   if(left>=needed){rounds=i;break}
  }
 }
 const result=repeatHarvest(plan,extra);
 assert.equal(result.rounds,rounds);
 if(rounds!==null)assert.equal(result.remaining,left-needed);
}
""")


if __name__ == "__main__":
    unittest.main()
