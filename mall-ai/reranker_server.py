"""
BGE Reranker 微服务
启动: pip install fastapi uvicorn sentence-transformers torch
      python reranker_server.py

首次运行时自动下载 BAAI/bge-reranker-v2-m3 模型（约 1.5GB）
"""
from fastapi import FastAPI
from pydantic import BaseModel
from sentence_transformers import CrossEncoder
import torch

app = FastAPI(title="BGE Reranker")

# ---------- 模型加载 ----------
device = "cuda" if torch.cuda.is_available() else "cpu"
print(f"Loading BGE Reranker on {device}...")
model = CrossEncoder("BAAI/bge-reranker-small", device=device, max_length=512)
print("BGE Reranker loaded successfully.")


class RerankRequest(BaseModel):
    query: str
    documents: list[str]
    top_k: int | None = None


class RerankResult(BaseModel):
    index: int
    score: float
    text: str


@app.post("/rerank")
def rerank(req: RerankRequest):
    """对候选文档进行重排序，返回降序排列的结果"""
    pairs = [[req.query, doc] for doc in req.documents]
    scores = model.predict(pairs, show_progress_bar=False)

    results = sorted(
        [RerankResult(index=i, score=float(s), text=req.documents[i])
         for i, s in enumerate(scores)],
        key=lambda r: r.score, reverse=True,
    )
    if req.top_k:
        results = results[:req.top_k]
    return {"results": [r.model_dump() for r in results]}


if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=9999)