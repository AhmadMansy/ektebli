"""Makes model.f16 from libtashkeel.onnx (github.com/mush42/libtashkeel, MIT; needs onnx and numpy).
Half-precision weights one after the other, in the order src/tashkeel.rs reads them."""
import re, sys
import numpy as np, onnx
from onnx import numpy_helper
g = onnx.load(sys.argv[1]).graph
w = {t.name: numpy_helper.to_array(t) for t in g.initializer}
out = []
put = lambda a: out.append(np.asarray(a, dtype=np.float32).ravel())
def mats(prefix):  # unnamed weights, by the node that uses them
    for n in g.node:
        if n.output[0].startswith(prefix) and n.op_type in ("MatMul", "Conv", "GRU"):
            names = [i for i in n.input if i.startswith("onnx::")]
            if names: yield n, names
def named(prefix): return [x for _, x in mats(prefix)][0][0]
put(w["char_emb.weight"]); put(w["diac_emb.weight"]); put(w["hint_scale"]); put(w["pos_enc.scale"])
for i in range(3): put(w[named(f"/dense/dense.{i}/")]); put(w[f"dense.{i}.bias"])
for i in range(4): put(w[named(f"/conv.{i}/")]); put(w[f"conv.{i}.conv.bias"])
for l in range(3):
    a, p = f"attn_layers.{l}.", f"/attn_layers.{l}/"
    def norm(n): put(w[a + n + ".weight"]); put(w[a + n + ".bias"])
    def ffm(n):
        norm(f"{n}.ffm.0")
        for k in (1, 4): put(w[named(f"{p}{n}/ffm/ffm.{k}/")]); put(w[f"{a}{n}.ffm.{k}.bias"])
    ffm("ffm1"); norm("attn.layernorm")
    for k in "qkvo": put(w[named(f"{p}attn/attn/{k}_proj/")])
    norm("ccm.layernorm")
    for k in (1, 2, 3):
        for x in [x for n, x in mats(f"{p}ccm/gru{k}/") if n.op_type == "GRU"][0]: put(w[x])
    norm("ccm.batchnorm"); put(w[a + "ccm.batchnorm.running_mean"]); put(w[a + "ccm.batchnorm.running_var"])
    ffm("ffm2"); norm("post_norm")
norm_ = "res_layernorm"
put(w[norm_ + ".weight"]); put(w[norm_ + ".bias"]); put(w[named("/fc_out/")]); put(w["fc_out.bias"])
np.concatenate(out).astype("<f2").tofile(sys.argv[2])
print(sum(map(len, out)), "weights of", sum(x.size for x in w.values()))
