// SPDX-License-Identifier: Apache-2.0
/* A bounded framing inspector, not a GRIB value decoder. */
'use strict';

const MAX_BYTES = 1024 * 1024;
const MAX_MESSAGES = 100;
const MAX_FIELDS = 256;
const CHUNK = 32768;
const TIMEOUT = 20000;
let controller;
let started = false;

class Stop extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

function number(bytes, pos, len) {
  let value = 0;
  for (let i = 0; i < len; i++) value = value * 256 + bytes[pos + i];
  return value;
}

function referenceTime(year, month, day, hour, minute, second) {
  if (year < 1 || year > 9999 || month < 1 || month > 12 || hour > 23 ||
      minute > 59 || (second !== null && second > 59)) return null;
  const leap = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
  const days = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
  if (day < 1 || day > days[month - 1]) return null;
  const two = value => String(value).padStart(2, '0');
  return String(year).padStart(4, '0') + '-' + two(month) + '-' + two(day) + ' ' +
    two(hour) + ':' + two(minute) + (second === null ? '' : ':' + two(second)) + ' UTC';
}

function parseMessage(bytes, offset, length, edition) {
  const end = offset + length - 4;
  if (bytes[end] !== 55 || bytes[end + 1] !== 55 || bytes[end + 2] !== 55 || bytes[end + 3] !== 55)
    throw new Stop('invalid', 'Missing GRIB end marker.');
  const result = { offset, length, edition };
  if (edition === 1) {
    let pos = offset + 8;
    function section(minimum) {
      if (pos + 3 > end) throw new Stop('invalid', 'Truncated GRIB1 section header.');
      const size = number(bytes, pos, 3);
      if (size < minimum || size > end - pos) throw new Stop('invalid', 'Invalid GRIB1 section length.');
      const start = pos;
      pos += size;
      return start;
    }
    const pds = section(28);
    result.centre = bytes[pds + 4];
    result.parameterTable = bytes[pds + 3];
    result.parameter = bytes[pds + 8];
    const year = bytes[pds + 12], century = bytes[pds + 24];
    result.referenceTime = year <= 99 && century >= 1 && century <= 100
      ? referenceTime((century - 1) * 100 + year, bytes[pds + 13], bytes[pds + 14],
        bytes[pds + 15], bytes[pds + 16], null) : null;
    const flags = bytes[pds + 7];
    if (flags & 128) section(6);
    if (flags & 64) section(6);
    section(11);
    if (pos !== end) throw new Stop('invalid', 'GRIB1 sections do not fill the message.');
    result.fields = 1;
  } else {
    result.discipline = bytes[offset + 6];
    let pos = offset + 16, expected = 1, fields = 0;
    let seenGrid = false, seenProduct = false, seenRepresentation = false, seenBitmap = false;
    let product;
    result.products = [];
    while (pos < end) {
      if (end - pos < 5) throw new Stop('invalid', 'Truncated GRIB2 section header.');
      const size = number(bytes, pos, 4), id = bytes[pos + 4];
      if (expected === 8 && id >= 2 && id <= 7) expected = id;
      if (expected === 2 && id === 3) expected = 3;
      const minimum = [0, 21, 5, 14, 9, 11, 6, 5][id];
      if (!minimum || size < minimum || size > end - pos || id !== expected)
        throw new Stop('invalid', 'Invalid GRIB2 section length or order.');
      if (id === 1) {
        result.centre = number(bytes, pos + 5, 2);
        result.subcentre = number(bytes, pos + 7, 2);
        result.referenceTime = referenceTime(number(bytes, pos + 12, 2), bytes[pos + 14],
          bytes[pos + 15], bytes[pos + 16], bytes[pos + 17], bytes[pos + 18]);
      }
      if (id === 3) seenGrid = true;
      if (id === 4) {
        seenProduct = true;
        const productTemplate = number(bytes, pos + 7, 2);
        const supported = productTemplate === 0 || productTemplate === 8;
        if (supported && size < (productTemplate === 0 ? 34 : 58))
          throw new Stop('invalid', 'Truncated GRIB2 product template.');
        product = {
          productTemplate,
          parameterStatus: supported ? 'supported' : 'unsupported',
          category: supported && bytes[pos + 9] !== 255 ? bytes[pos + 9] : null,
          parameter: supported && bytes[pos + 10] !== 255 ? bytes[pos + 10] : null
        };
      }
      if (id === 5) seenRepresentation = true;
      if (id === 6) seenBitmap = true;
      if (id === 7) {
        if (!seenGrid || !seenProduct || !seenRepresentation || !seenBitmap)
          throw new Stop('invalid', 'Incomplete GRIB2 field sections.');
        if (++fields > MAX_FIELDS) throw new Stop('unsupported', 'GRIB2 field limit exceeded.');
        result.products.push(product);
      }
      pos += size;
      expected++;
    }
    if (expected !== 8 || !fields) throw new Stop('invalid', 'Incomplete GRIB2 message.');
    result.fields = fields;
  }
  return result;
}

async function inspect(url) {
  const parsedUrl = new URL(url, self.location.href);
  if (parsedUrl.origin !== self.location.origin || !/^https?:$/.test(parsedUrl.protocol))
    throw new Stop('error', 'Only same-origin files can be inspected.');
  const buffer = new Uint8Array(MAX_BYTES);
  let loaded = 0, total = null, etag = null;
  async function read(start, end) {
    const headers = { Range: 'bytes=' + start + '-' + end };
    if (etag !== null) headers['If-Match'] = etag;
    const response = await fetch(parsedUrl.href, {
      headers, signal: controller.signal, credentials: 'same-origin', cache: 'no-store', redirect: 'error'
    });
    const fail = function(message) {
      if (response.body) response.body.cancel().catch(function() {});
      throw new Stop('error', message);
    };
    if (response.status !== 206) fail('Range request failed or was not honoured (HTTP ' + response.status + ').');
    if (!response.url || new URL(response.url).origin !== self.location.origin)
      fail('Range response was not same-origin.');
    const range = response.headers.get('Content-Range');
    const match = range && /^bytes (\d+)-(\d+)\/(\d+)$/.exec(range);
    if (!match) fail('Missing or invalid Content-Range.');
    const actualStart = Number(match[1]), actualEnd = Number(match[2]), actualTotal = Number(match[3]);
    if (![actualStart, actualEnd, actualTotal].every(Number.isSafeInteger) ||
        actualStart !== start || actualEnd !== end || actualTotal <= end ||
        range !== 'bytes ' + start + '-' + end + '/' + actualTotal ||
        (total !== null && actualTotal !== total)) fail('Inconsistent Content-Range.');
    const version = response.headers.get('ETag');
    if (!version || version === '*' || version.startsWith('W/') ||
        /[\r\n,]/.test(version) || (etag !== null && version !== etag))
      fail('Missing or changed file version.');
    const contentLength = response.headers.get('Content-Length');
    if (contentLength !== null && (!/^\d+$/.test(contentLength) || Number(contentLength) !== end - start + 1))
      fail('Unexpected range length.');
    if (!response.body) fail('Streaming response unavailable.');
    const reader = response.body.getReader();
    let position = start;
    try {
      for (;;) {
        const part = await reader.read();
        if (part.done) break;
        if (part.value.length > end + 1 - position) {
          controller.abort();
          throw new Stop('error', 'Unexpected range length.');
        }
        buffer.set(part.value, position);
        position += part.value.length;
      }
    } finally { reader.releaseLock(); }
    if (position !== end + 1) throw new Stop('error', 'Truncated range response.');
    total = actualTotal;
    etag = version;
    loaded = end + 1;
  }
  async function ensure(end) {
    if (end > total) throw new Stop('invalid', 'Truncated GRIB message.');
    if (end > MAX_BYTES) throw new Stop('partial', 'Inspection byte limit reached.');
    while (loaded < end) await read(loaded, Math.min(total, MAX_BYTES, loaded + CHUNK) - 1);
  }

  const messages = [];
  try {
    await read(0, 0);
    let pos = 0;
    while (pos < total) {
      await ensure(pos + 1);
      if (buffer[pos] === 0) {
        while (pos < loaded && buffer[pos] === 0) pos++;
        continue;
      }
      if (messages.length >= MAX_MESSAGES) throw new Stop('partial', 'Message limit reached.');
      await ensure(pos + 8);
      if (buffer[pos] !== 71 || buffer[pos + 1] !== 82 || buffer[pos + 2] !== 73 || buffer[pos + 3] !== 66)
        throw new Stop('invalid', 'Expected a GRIB signature or zero padding.');
      const edition = buffer[pos + 7];
      let length;
      if (edition === 1) {
        length = number(buffer, pos + 4, 3);
        if (length & 0x800000) throw new Stop('unsupported', 'GRIB1 large-block encoding is not supported.');
      } else if (edition === 2) {
        await ensure(pos + 16);
        length = number(buffer, pos + 8, 8);
        if (!Number.isSafeInteger(length)) throw new Stop('unsupported', 'GRIB2 message length is too large.');
      } else throw new Stop('unsupported', 'Only GRIB editions 1 and 2 are supported.');
      if (length < (edition === 1 ? 12 : 20)) throw new Stop('invalid', 'Invalid GRIB message length.');
      if (length > MAX_BYTES) throw new Stop('unsupported', 'GRIB message exceeds the inspection size limit.');
      await ensure(pos + length);
      messages.push(parseMessage(buffer, pos, length, edition));
      pos += length;
    }
    if (!messages.length) throw new Stop('invalid', 'No GRIB messages found.');
    return { type: 'result', status: 'complete', message: 'Framing inspection complete.', count: messages.length, messages };
  } catch (error) {
    if (error.name === 'AbortError') throw error;
    if (!(error instanceof Stop)) throw error;
    return { type: 'result', status: error.status, message: error.message, count: messages.length, messages };
  }
}

self.onmessage = async function(event) {
  const data = event.data || {};
  if (data.type === 'cancel') { if (controller) controller.abort(); return; }
  if (data.type !== 'start' || started || typeof data.url !== 'string') return;
  started = true;
  controller = new AbortController();
  const timer = setTimeout(function() { controller.abort(); }, TIMEOUT);
  try {
    self.postMessage(await inspect(data.url));
  } catch (error) {
    self.postMessage({ type: 'result', status: error.name === 'AbortError' ? 'cancelled' : 'error',
      message: error.name === 'AbortError' ? 'Inspection cancelled or timed out.' : 'Inspection failed.',
      count: 0, messages: [] });
  } finally { clearTimeout(timer); }
};
