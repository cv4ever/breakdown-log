FROM oven/bun:1.4.5-alpine@sha256:da816670775f4c2b4e990b6b1847cf5540dcdc721a42033dd331ce7a88ba6a3b
WORKDIR /app
COPY src ./src
COPY package.json ./
# A new named volume copies this directory's owner, so the bun user can write photos.
RUN mkdir -p /data/photos && chown bun:bun /data/photos
USER bun
ENV PORT=3000 PHOTO_DIR=/data/photos
EXPOSE 3000
CMD ["bun", "src/server.ts"]
