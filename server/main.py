from fastapi import FastAPI

app = FastAPI()

@app.get("/")
def home():
    return {"message": "UNO server is working!"}