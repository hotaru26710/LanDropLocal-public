'use strict';
// No release channel is configured for the source-only distribution.
module.exports = function update(request, response, reply) {
  if (request.method === 'GET' && request.url === '/update/check') {
    return reply(200, {versionCode: 0});
  }
  return reply(404, 'no_release');
};
