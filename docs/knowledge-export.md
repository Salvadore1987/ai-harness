## Что внутри

Этот файл — `docs/knowledge-export.md` репозитория harness и одновременно часть `README.md` каждого
архива. **Выгрузка содержит текст ваших документов**: передавайте её так же осторожно, как сами
документы.

Формат `bundle` — ZIP `<имя>.harness-kb.zip`:

| Файл | Что в нём |
|---|---|
| `manifest.json` | Версия формата, имя, источники, модель эмбеддингов, параметры нарезки, число фрагментов |
| `chunks.jsonl` | Строка на фрагмент: `id` (UUIDv7), `text`, `metadata` |
| `vectors.npy` | Матрица NumPy float32 `[фрагменты, измерения]`; строка = строка `chunks.jsonl`. Нет, если выгружено без векторов |
| `README.md` | Этот текст |

Формат `jsonl` — один файл: те же строки с вектором в поле `embedding`. Манифеста в нём нет,
поэтому загрузить обратно в harness можно только `bundle`.

Поля `metadata`: `source` — имя источника, `path` — путь документа (начинается с имени источника),
`startLine` и `endLine`, `title` — заголовок раздела Markdown, `sessionId` — для сохранённого
разговора, `sha256` документа. Пустых полей нет.

## Когда векторы можно взять как есть

Векторы сравнимы, только если запрос эмбеддит **та же модель** с тем же `queryInstruction`, а новые
документы — с тем же `documentPrefix` (всё это в `manifest.json`, раздел `embedding`). Векторы
нормированы, метрика — cosine. С другой моделью берите только `text` и `metadata` и считайте
векторы заново: поиск по чужим векторам не упадёт, а молча вернёт не то.

## Общая часть

Распакуйте архив и запускайте примеры из его папки (`pip install numpy`). Вектор запроса считает
Ollama, поэтому модель из манифеста должна быть в нём скачана.

```python
import json
import urllib.request

import numpy as np

manifest = json.load(open("manifest.json", encoding="utf-8"))
chunks = [json.loads(line) for line in open("chunks.jsonl", encoding="utf-8")]
vectors = np.load("vectors.npy")
model = manifest["embedding"]
assert vectors.shape == (manifest["chunks"], model["dimensions"]) and len(chunks) == len(vectors)


def embed_query(text):
    body = {"model": model["model"], "input": [model["queryInstruction"] + text]}
    request = urllib.request.Request("http://localhost:11434/api/embed",
                                     json.dumps(body).encode(), {"Content-Type": "application/json"})
    vector = np.array(json.load(urllib.request.urlopen(request))["embeddings"][0], dtype="float32")
    return vector / np.linalg.norm(vector)


question = embed_query("о чём эти документы?")
for i in np.argsort(-(vectors @ question))[:3]:
    print(chunks[i]["metadata"]["path"], chunks[i]["text"][:80])
```

Следующие примеры продолжают этот код.

## Qdrant

`pip install qdrant-client`

```python
from qdrant_client import QdrantClient
from qdrant_client.models import Distance, PointStruct, VectorParams

client = QdrantClient(":memory:")  # или QdrantClient("http://localhost:6333")
client.create_collection(manifest["name"], vectors_config=VectorParams(
    size=model["dimensions"], distance=Distance.COSINE))
client.upload_points(manifest["name"], (
    PointStruct(id=c["id"], vector=v.tolist(), payload={"text": c["text"], "metadata": c["metadata"]})
    for c, v in zip(chunks, vectors)))
for hit in client.query_points(manifest["name"], query=question.tolist(), limit=3).points:
    print(hit.score, hit.payload["metadata"]["path"])
```

## Chroma

`pip install chromadb`

```python
import chromadb

collection = chromadb.EphemeralClient().create_collection(  # или PersistentClient(path=...)
    "harness-" + manifest["name"], embedding_function=None,
    configuration={"hnsw": {"space": "cosine"}})
for start in range(0, len(chunks), 1000):
    part = chunks[start:start + 1000]
    collection.add(ids=[c["id"] for c in part], documents=[c["text"] for c in part],
                   metadatas=[c["metadata"] for c in part],
                   embeddings=vectors[start:start + 1000])
print(collection.query(query_embeddings=[question], n_results=3)["metadatas"])
```

## PostgreSQL + pgvector

`pip install "psycopg[binary]"`

```python
import psycopg

with psycopg.connect("postgresql://localhost/postgres") as connection:
    connection.execute("CREATE EXTENSION IF NOT EXISTS vector")
    connection.execute(f"""CREATE TABLE knowledge (id uuid PRIMARY KEY, text text NOT NULL,
        metadata jsonb NOT NULL, embedding vector({int(model["dimensions"])}) NOT NULL)""")
    with connection.cursor().copy(
            "COPY knowledge (id, text, metadata, embedding) FROM STDIN") as copy:
        for c, v in zip(chunks, vectors):
            copy.write_row((c["id"], c["text"].replace("\0", ""),
                            json.dumps(c["metadata"]), json.dumps(v.tolist())))
    print(connection.execute(
        "SELECT metadata->>'path' FROM knowledge ORDER BY embedding <=> %s::vector LIMIT 3",
        (json.dumps(question.tolist()),)).fetchall())
```

## LangChain

Поверх коллекции Qdrant из примера выше: `pip install langchain-qdrant langchain-ollama`

```python
from langchain_ollama import OllamaEmbeddings
from langchain_qdrant import QdrantVectorStore

store = QdrantVectorStore(client, manifest["name"], OllamaEmbeddings(model=model["model"]),
                          content_payload_key="text", metadata_payload_key="metadata")
for document in store.similarity_search(model["queryInstruction"] + "о чём эти документы?", k=3):
    print(document.metadata["path"])
```

## LlamaIndex

`pip install llama-index-core llama-index-embeddings-ollama`

```python
from llama_index.core import VectorStoreIndex
from llama_index.core.schema import TextNode
from llama_index.embeddings.ollama import OllamaEmbedding

nodes = [TextNode(id_=c["id"], text=c["text"], metadata=c["metadata"], embedding=v.tolist())
         for c, v in zip(chunks, vectors)]
index = VectorStoreIndex(nodes, embed_model=OllamaEmbedding(model_name=model["model"]))
for hit in index.as_retriever(similarity_top_k=3).retrieve(
        model["queryInstruction"] + "о чём эти документы?"):
    print(hit.score, hit.metadata["path"])
```

## Другой harness

Загрузите `bundle` как есть. Если активна та же модель эмбеддингов, векторы берутся из архива,
иначе текст эмбеддится заново. Занятое имя получает номер (`docs-2`). Файлов-источников на новой
машине нет, поэтому загруженные документы живут только в индексе: переиндексация их сохраняет, но не
обновляет.
