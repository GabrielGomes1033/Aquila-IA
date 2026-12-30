"""Prepara a voz da AQUILA. Uso: voz.py <modelo completo> <saída>

Guarda os pesos em 16 bits, a metade do tamanho, e deixa todas as contas em 32 bits. O modelo de 16 bits pronto faz
também as contas em 16 bits quando o processador permite: no celular a voz sai rouca e algumas frases saem mudas.
"""
import sys

import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper

model = onnx.load(sys.argv[1])
graph = model.graph
casts = []
for i, weight in enumerate(graph.initializer):
    if weight.data_type != TensorProto.FLOAT:
        continue
    full = numpy_helper.to_array(weight)
    if full.size < 256:
        continue
    half = full.astype(np.float16)
    if not np.isfinite(half).all():
        continue
    name = weight.name
    graph.initializer[i].CopyFrom(numpy_helper.from_array(half, name + ".16"))
    casts.append(helper.make_node("Cast", [name + ".16"], [name], name=name + ".32", to=TensorProto.FLOAT))
nodes = casts + list(graph.node)
del graph.node[:]
graph.node.extend(nodes)
onnx.checker.check_model(model)
with open(sys.argv[2], "wb") as out:
    out.write(model.SerializeToString(deterministic=True))
print(len(casts), "pesos em 16 bits")
