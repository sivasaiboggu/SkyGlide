import subprocess
import shutil
from pathlib import Path
import tempfile
import unittest


class TaskProgress(unittest.TestCase):
    @unittest.skipUnless(shutil.which("g++"), "Requires C++ compiler")
    def test_native_guard(self):
        source = r"""
#include "windows/task_progress.h"
#include <cassert>
int main(){
 TaskProgress p;
 for(int i=0;i<50;++i)assert(p.observe(std::to_string(i)));
 assert(p.stalled==0);
 assert(p.same("49") && !p.same("48") && p.stalled==0);
 assert(p.observe("49") && p.stalled==1);
 assert(p.observe("49") && p.stalled==2);
 assert(!p.observe("49"));
 p={};
 assert(p.observe("A") && p.observe("B") && p.observe("A"));
 assert(p.observe("C") && p.stalled==0);
 assert(p.observe("B") && p.observe("C") && !p.observe("B"));
}
"""
        with tempfile.TemporaryDirectory() as folder:
            exe = Path(folder) / "progress"
            subprocess.run(["g++", "-std=c++17", "-I", str(Path(__file__).resolve().parents[1]),
                            "-x", "c++", "-", "-o", str(exe)], input=source, text=True, check=True)
            subprocess.run([str(exe)], check=True)
